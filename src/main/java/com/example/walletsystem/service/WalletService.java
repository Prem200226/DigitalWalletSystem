package com.example.walletsystem.service;

import com.example.walletsystem.dto.wallet.AddMoneyRequest;
import com.example.walletsystem.dto.wallet.TransactionResponse;
import com.example.walletsystem.dto.wallet.TransferRequest;
import com.example.walletsystem.dto.wallet.WalletResponse;
import com.example.walletsystem.dto.wallet.PageResponse;
import com.example.walletsystem.entity.Transaction;
import com.example.walletsystem.entity.User;
import com.example.walletsystem.entity.Wallet;
import com.example.walletsystem.enums.TransactionStatus;
import com.example.walletsystem.enums.TransactionType;
import com.example.walletsystem.exception.InsufficientBalanceException;
import com.example.walletsystem.exception.ResourceConflictException;
import com.example.walletsystem.exception.ResourceNotFoundException;
import com.example.walletsystem.exception.InvalidAmountException;
import com.example.walletsystem.exception.MissingIdempotencyKeyException;
import com.example.walletsystem.exception.IdempotencyKeyConflictException;
import com.example.walletsystem.exception.WalletNotFoundException;
import com.example.walletsystem.repository.TransactionRepository;
import com.example.walletsystem.repository.UserRepository;
import com.example.walletsystem.repository.WalletRepository;
import jakarta.persistence.EntityManager;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;

@Service
public class WalletService {

    private final UserRepository userRepository;
    private final WalletRepository walletRepository;
    private final TransactionRepository transactionRepository;
    private final EntityManager entityManager;

    public WalletService(UserRepository userRepository,
                         WalletRepository walletRepository,
                         TransactionRepository transactionRepository,
                         EntityManager entityManager) {
        this.userRepository = userRepository;
        this.walletRepository = walletRepository;
        this.transactionRepository = transactionRepository;
        this.entityManager = entityManager;
    }

    @Transactional
    public TransactionResponse addMoney(String email, String idempotencyKey,
                                        AddMoneyRequest request) {
        validateIdempotencyKey(idempotencyKey);

        BigDecimal amount = normalizeAmount(request.amount());

        User user = userRepository.findByEmailForUpdate(email)
                .orElseThrow(() -> new UsernameNotFoundException("User not found"));

        java.util.Optional<Transaction> existing =
                transactionRepository.findByIdempotencyKeyAndInitiatingUser_Id(
                        idempotencyKey, user.getId());
        if (existing.isPresent()) {
            return replay(existing.get(), amount);
        }

        Wallet wallet = walletRepository.findByUser_Id(user.getId())
                .orElseThrow(() -> new IllegalStateException("Wallet not found for user"));

        existing = transactionRepository.findByIdempotencyKeyAndInitiatingUser_Id(
                idempotencyKey, user.getId());
        if (existing.isPresent()) {
            return replay(existing.get(), amount);
        }

        wallet.setBalance(wallet.getBalance().add(amount).setScale(2, RoundingMode.HALF_UP));
        walletRepository.saveAndFlush(wallet);

        Transaction transaction = new Transaction(
                null,
                wallet,
                amount,
                TransactionType.ADD,
                TransactionStatus.SUCCESS,
                idempotencyKey,
                user);

        try {
            transactionRepository.saveAndFlush(transaction);
        } catch (DataIntegrityViolationException exception) {
            throw new IdempotencyKeyConflictException("Idempotency key has already been used");
        }

        return TransactionResponse.from(transaction);
    }

    @Transactional
    public TransactionResponse transferMoney(String senderEmail, String idempotencyKey,
                                             TransferRequest request) {
        validateIdempotencyKey(idempotencyKey);
        BigDecimal amount = normalizeAmount(request.amount());
        String receiverEmail = request.receiverEmail().trim().toLowerCase(java.util.Locale.ROOT);

        User sender = userRepository.findByEmail(senderEmail)
                .orElseThrow(() -> new UsernameNotFoundException("User not found"));
        User receiver = userRepository.findByEmail(receiverEmail)
                .orElseThrow(() -> new ResourceNotFoundException("Receiver not found"));

        if (sender.getId().equals(receiver.getId())) {
            throw new ResourceConflictException("Sender and receiver must be different users");
        }

        java.util.Optional<Transaction> existingBeforeLock =
                transactionRepository.findByIdempotencyKey(idempotencyKey);
        if (existingBeforeLock.isPresent()) {
            Transaction transaction = existingBeforeLock.get();
            boolean samePayload = transaction.getType() == TransactionType.TRANSFER
                    && transaction.getAmount().compareTo(amount) == 0
                    && transaction.getInitiatingUser().getId().equals(sender.getId())
                    && transaction.getFromWallet() != null
                    && transaction.getToWallet() != null
                    && transaction.getFromWallet().getUser().getId().equals(sender.getId())
                    && transaction.getToWallet().getUser().getId().equals(receiver.getId());
            if (samePayload) {
                return TransactionResponse.from(transaction);
            }
            throw new ResourceConflictException(
                    "Idempotency key was reused with a different transfer payload");
        }

        java.util.List<Long> userIds = java.util.stream.Stream.of(sender.getId(), receiver.getId())
                .sorted()
                .distinct()
                .toList();
        entityManager.clear();
        java.util.List<Wallet> lockedWallets =
                walletRepository.findByUserIdsForUpdateInConsistentOrder(userIds);

        java.util.Map<Long, Wallet> walletsByUserId = lockedWallets.stream()
                .collect(java.util.stream.Collectors.toMap(wallet -> wallet.getUser().getId(), wallet -> wallet));
        Wallet lockedSenderWallet = walletsByUserId.get(sender.getId());
        Wallet lockedReceiverWallet = walletsByUserId.get(receiver.getId());
        if (lockedSenderWallet == null || lockedReceiverWallet == null) {
            throw new ResourceNotFoundException("Wallet not found");
        }

        java.util.Optional<Transaction> existing =
                transactionRepository.findByIdempotencyKey(idempotencyKey);
        if (existing.isPresent()) {
            Transaction transaction = existing.get();
            boolean samePayload = transaction.getType() == TransactionType.TRANSFER
                    && transaction.getAmount().compareTo(amount) == 0
                    && transaction.getInitiatingUser().getId().equals(sender.getId())
                    && transaction.getFromWallet() != null
                    && transaction.getToWallet() != null
                    && transaction.getFromWallet().getUser().getId().equals(sender.getId())
                    && transaction.getToWallet().getUser().getId().equals(receiver.getId());
            if (!samePayload) {
                throw new ResourceConflictException(
                        "Idempotency key was reused with a different transfer payload");
            }
            return TransactionResponse.from(transaction);
        }

        if (lockedSenderWallet.getBalance().compareTo(amount) < 0) {
            throw new InsufficientBalanceException("Insufficient balance in the wallet");
        }

        lockedSenderWallet.setBalance(
                lockedSenderWallet.getBalance().subtract(amount).setScale(2, RoundingMode.HALF_UP));
        lockedReceiverWallet.setBalance(
                lockedReceiverWallet.getBalance().add(amount).setScale(2, RoundingMode.HALF_UP));

        walletRepository.saveAndFlush(lockedSenderWallet);
        walletRepository.saveAndFlush(lockedReceiverWallet);

        Transaction transaction = new Transaction(
                lockedSenderWallet,
                lockedReceiverWallet,
                amount,
                TransactionType.TRANSFER,
                TransactionStatus.SUCCESS,
                idempotencyKey,
                sender);

        try {
            transactionRepository.saveAndFlush(transaction);
        } catch (DataIntegrityViolationException exception) {
            throw new IdempotencyKeyConflictException("Idempotency key has already been used");
        }

        return TransactionResponse.from(transaction);
    }

    @Transactional(readOnly = true)
    public WalletResponse getWallet(String email) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new UsernameNotFoundException("User not found"));

        Wallet wallet = walletRepository.findByUser_Id(user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Wallet not found"));

        return WalletResponse.from(wallet);
    }

    @Transactional(readOnly = true)
    public PageResponse<TransactionResponse> getTransactionHistory(String email, Pageable pageable) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new UsernameNotFoundException("User not found"));

        Wallet wallet = walletRepository.findByUser_Id(user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Wallet not found"));

        Pageable descending = PageRequest.of(
                pageable.getPageNumber(),
                pageable.getPageSize(),
                Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<Transaction> transactionPage =
                transactionRepository.findWalletHistory(wallet.getId(), descending);

        java.util.List<TransactionResponse> content = transactionPage.getContent().stream()
                .map(TransactionResponse::from)
                .toList();

        return new PageResponse<>(
                content,
                transactionPage.getNumber(),
                transactionPage.getSize(),
                transactionPage.getTotalElements(),
                transactionPage.getTotalPages());
    }

    private void validateIdempotencyKey(String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new MissingIdempotencyKeyException("Idempotency-Key header is required");
        }
    }

    private BigDecimal normalizeAmount(BigDecimal amount) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new InvalidAmountException("Amount must be greater than zero");
        }
        BigDecimal normalized = amount.setScale(2, RoundingMode.HALF_UP);
        if (normalized.compareTo(BigDecimal.ZERO) <= 0) {
            throw new InvalidAmountException("Amount must be greater than zero");
        }
        return normalized;
    }

    private TransactionResponse replay(Transaction transaction, BigDecimal requestedAmount) {
        if (transaction.getAmount().compareTo(requestedAmount) != 0) {
            throw new IdempotencyKeyConflictException("Idempotency key was reused with a different payload");
        }
        return TransactionResponse.from(transaction);
    }
}

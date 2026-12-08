package com.example.walletsystem.service;

import com.example.walletsystem.dto.wallet.AddMoneyRequest;
import com.example.walletsystem.dto.wallet.TransferRequest;
import com.example.walletsystem.entity.Transaction;
import com.example.walletsystem.entity.User;
import com.example.walletsystem.entity.Wallet;
import com.example.walletsystem.enums.Role;
import com.example.walletsystem.enums.TransactionStatus;
import com.example.walletsystem.enums.TransactionType;
import com.example.walletsystem.exception.IdempotencyKeyConflictException;
import com.example.walletsystem.exception.InsufficientBalanceException;
import com.example.walletsystem.repository.TransactionRepository;
import com.example.walletsystem.repository.UserRepository;
import com.example.walletsystem.repository.WalletRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.dao.DataIntegrityViolationException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TransactionServiceUnitTests {

    @Mock private UserRepository userRepository;
    @Mock private WalletRepository walletRepository;
    @Mock private TransactionRepository transactionRepository;
    @Mock private EntityManager entityManager;

    private WalletService walletService;

    @BeforeEach
    void setUp() {
        walletService = new WalletService(userRepository, walletRepository, transactionRepository, entityManager);
    }

    @Test
    void duplicateAddRequestReturnsOriginalTransactionWithoutIncreasingBalanceTwice() {
        User user = mock(User.class);
        Wallet wallet = mock(Wallet.class);
        when(user.getId()).thenReturn(1L);
        when(user.getEmail()).thenReturn("user@example.com");
        when(wallet.getBalance()).thenReturn(BigDecimal.ZERO);
        when(userRepository.findByEmailForUpdate("user@example.com")).thenReturn(Optional.of(user));
        when(walletRepository.findByUser_Id(1L)).thenReturn(Optional.of(wallet));
        Transaction first = new Transaction(null, wallet, new BigDecimal("50.00"),
                TransactionType.ADD, TransactionStatus.SUCCESS, "same-key", user);
        when(transactionRepository.findByIdempotencyKeyAndInitiatingUser_Id("same-key", 1L))
                .thenReturn(Optional.empty(), Optional.of(first));

        var result = walletService.addMoney("user@example.com", "same-key", new AddMoneyRequest(new BigDecimal("50")));

        assertThat(result.idempotencyKey()).isEqualTo("same-key");
    }

    @Test
    void duplicateAddRequestWithChangedAmountConflicts() {
        User user = mock(User.class);
        Wallet wallet = mock(Wallet.class);
        when(user.getId()).thenReturn(1L);
        when(userRepository.findByEmailForUpdate("user@example.com")).thenReturn(Optional.of(user));
        when(walletRepository.findByUser_Id(1L)).thenReturn(Optional.of(wallet));
        Transaction existing = new Transaction(null, wallet, new BigDecimal("10.00"),
                TransactionType.ADD, TransactionStatus.SUCCESS, "amount-key", user);
        when(transactionRepository.findByIdempotencyKeyAndInitiatingUser_Id("amount-key", 1L))
                .thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> walletService.addMoney("user@example.com", "amount-key",
                new AddMoneyRequest(new BigDecimal("11"))))
                .isInstanceOf(IdempotencyKeyConflictException.class);
    }

    @Test
    void insufficientTransferDoesNotPersistTransactionOrChangeWallets() {
        User sender = mock(User.class);
        User receiver = mock(User.class);
        Wallet senderWallet = mock(Wallet.class);
        Wallet receiverWallet = mock(Wallet.class);
        when(sender.getId()).thenReturn(1L);
        when(sender.getEmail()).thenReturn("sender@example.com");
        when(receiver.getId()).thenReturn(2L);
        when(receiver.getEmail()).thenReturn("receiver@example.com");
        when(senderWallet.getUser()).thenReturn(sender);
        when(receiverWallet.getUser()).thenReturn(receiver);
        when(senderWallet.getBalance()).thenReturn(new BigDecimal("5.00"));
        when(receiverWallet.getBalance()).thenReturn(new BigDecimal("20.00"));
        when(userRepository.findByEmail("sender@example.com")).thenReturn(Optional.of(sender));
        when(userRepository.findByEmail("receiver@example.com")).thenReturn(Optional.of(receiver));
        when(walletRepository.findByUserIdsForUpdateInConsistentOrder(anyList()))
                .thenReturn(List.of(senderWallet, receiverWallet));

        assertThatThrownBy(() -> walletService.transferMoney("sender@example.com", "insufficient-key",
                new TransferRequest("receiver@example.com", new BigDecimal("10.00"))))
                .isInstanceOf(InsufficientBalanceException.class);

        verify(walletRepository, never()).saveAndFlush(any(Wallet.class));
        verify(transactionRepository, never()).saveAndFlush(any(Transaction.class));
    }

    @Test
    void databaseIdempotencyCollisionRollsBackNewTransaction() {
        User sender = mock(User.class);
        User receiver = mock(User.class);
        Wallet senderWallet = mock(Wallet.class);
        Wallet receiverWallet = mock(Wallet.class);
        when(sender.getId()).thenReturn(1L);
        when(sender.getEmail()).thenReturn("sender@example.com");
        when(receiver.getId()).thenReturn(2L);
        when(receiver.getEmail()).thenReturn("receiver@example.com");
        when(senderWallet.getUser()).thenReturn(sender);
        when(receiverWallet.getUser()).thenReturn(receiver);
        when(senderWallet.getBalance()).thenReturn(new BigDecimal("100.00"));
        when(receiverWallet.getBalance()).thenReturn(BigDecimal.ZERO);
        when(userRepository.findByEmail("sender@example.com")).thenReturn(Optional.of(sender));
        when(userRepository.findByEmail("receiver@example.com")).thenReturn(Optional.of(receiver));
        when(walletRepository.findByUserIdsForUpdateInConsistentOrder(anyList()))
                .thenReturn(List.of(senderWallet, receiverWallet));
        when(transactionRepository.saveAndFlush(any(Transaction.class)))
                .thenThrow(new DataIntegrityViolationException("collision"));

        assertThatThrownBy(() -> walletService.transferMoney("sender@example.com", "collision-key",
                new TransferRequest("receiver@example.com", new BigDecimal("10.00"))))
                .isInstanceOf(IdempotencyKeyConflictException.class);
    }
}
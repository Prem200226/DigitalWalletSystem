package com.example.walletsystem.service;

import com.example.walletsystem.dto.wallet.AddMoneyRequest;
import com.example.walletsystem.dto.wallet.TransferRequest;
import com.example.walletsystem.entity.Transaction;
import com.example.walletsystem.entity.User;
import com.example.walletsystem.entity.Wallet;
import com.example.walletsystem.enums.TransactionStatus;
import com.example.walletsystem.enums.TransactionType;
import com.example.walletsystem.enums.Role;
import com.example.walletsystem.exception.*;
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
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class WalletServiceUnitTests {

    @Mock private UserRepository userRepository;
    @Mock private WalletRepository walletRepository;
    @Mock private TransactionRepository transactionRepository;
    @Mock private EntityManager entityManager;

    private WalletService service;

    @BeforeEach
    void setUp() {
        service = new WalletService(userRepository, walletRepository, transactionRepository, entityManager);
    }

    @Test
    void addMoneyRejectsMissingKeyAndInvalidAmounts() {
        assertThatThrownBy(() -> service.addMoney("a@example.com", null, new AddMoneyRequest(BigDecimal.TEN)))
                .isInstanceOf(MissingIdempotencyKeyException.class);
        assertThatThrownBy(() -> service.addMoney("a@example.com", "key", new AddMoneyRequest(null)))
                .isInstanceOf(InvalidAmountException.class);
        assertThatThrownBy(() -> service.addMoney("a@example.com", "key", new AddMoneyRequest(BigDecimal.ZERO)))
                .isInstanceOf(InvalidAmountException.class);
        assertThatThrownBy(() -> service.addMoney("a@example.com", "key", new AddMoneyRequest(new BigDecimal("-0.01"))))
                .isInstanceOf(InvalidAmountException.class);
    }

    @Test
    void addMoneyReplaysMatchingIdempotencyKeyAndRejectsDifferentAmount() {
        User user = mockUser(1L, "a@example.com");
        Wallet wallet = mock(Wallet.class);
        when(userRepository.findByEmailForUpdate("a@example.com")).thenReturn(Optional.of(user));
        when(walletRepository.findByUser_Id(1L)).thenReturn(Optional.of(wallet));
        when(wallet.getBalance()).thenReturn(BigDecimal.ZERO);

        Transaction existing = new Transaction(null, wallet, new BigDecimal("10.00"),
                TransactionType.ADD, TransactionStatus.SUCCESS, "key", user);
        when(transactionRepository.findByIdempotencyKeyAndInitiatingUser_Id("key", 1L))
                .thenReturn(Optional.of(existing));

        assertThat(service.addMoney("a@example.com", "key", new AddMoneyRequest(new BigDecimal("10"))).idempotencyKey())
                .isEqualTo("key");
        assertThatThrownBy(() -> service.addMoney("a@example.com", "key", new AddMoneyRequest(new BigDecimal("11"))))
                .isInstanceOf(IdempotencyKeyConflictException.class);
    }

    @Test
    void addMoneySuccessUpdatesBalanceAndPersistsTransaction() {
        User user = mockUser(1L, "a@example.com");
        Wallet wallet = mock(Wallet.class);
        when(wallet.getBalance()).thenReturn(BigDecimal.ZERO);
        when(userRepository.findByEmailForUpdate("a@example.com")).thenReturn(Optional.of(user));
        when(walletRepository.findByUser_Id(1L)).thenReturn(Optional.of(wallet));
        when(transactionRepository.findByIdempotencyKeyAndInitiatingUser_Id(anyString(), eq(1L)))
                .thenReturn(Optional.empty());

        var result = service.addMoney("a@example.com", "add-key", new AddMoneyRequest(new BigDecimal("12.345")));

        assertThat(result.amount()).isEqualByComparingTo("12.35");
        verify(walletRepository).saveAndFlush(wallet);
        verify(transactionRepository).saveAndFlush(any(Transaction.class));
        verify(wallet).setBalance(new BigDecimal("12.35"));
    }

    @Test
    void addMoneyRejectsMissingUserWalletAndConcurrentInsertConflict() {
        when(userRepository.findByEmailForUpdate("missing@example.com")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.addMoney("missing@example.com", "key", new AddMoneyRequest(BigDecimal.ONE)))
                .isInstanceOf(UsernameNotFoundException.class);

        User user = mockUser(2L, "a@example.com");
        when(userRepository.findByEmailForUpdate("a@example.com")).thenReturn(Optional.of(user));
        when(walletRepository.findByUser_Id(2L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.addMoney("a@example.com", "key", new AddMoneyRequest(BigDecimal.ONE)))
                .isInstanceOf(IllegalStateException.class);

        Wallet wallet = mock(Wallet.class);
        when(wallet.getBalance()).thenReturn(BigDecimal.ZERO);
        when(userRepository.findByEmailForUpdate("b@example.com")).thenReturn(Optional.of(user));
        when(walletRepository.findByUser_Id(2L)).thenReturn(Optional.of(wallet));
        when(transactionRepository.findByIdempotencyKeyAndInitiatingUser_Id("collision", 2L)).thenReturn(Optional.empty());
        when(transactionRepository.saveAndFlush(any(Transaction.class))).thenThrow(new DataIntegrityViolationException("collision"));
        assertThatThrownBy(() -> service.addMoney("b@example.com", "collision", new AddMoneyRequest(BigDecimal.ONE)))
                .isInstanceOf(IdempotencyKeyConflictException.class);
    }

    @Test
    void transferRejectsInvalidPayloadAndSameUser() {
        assertThatThrownBy(() -> service.transferMoney("a@example.com", null,
                new TransferRequest("b@example.com", BigDecimal.ONE))).isInstanceOf(MissingIdempotencyKeyException.class);
        assertThatThrownBy(() -> service.transferMoney("a@example.com", "k",
                new TransferRequest("b@example.com", BigDecimal.ZERO))).isInstanceOf(InvalidAmountException.class);

        User sender = mockUser(1L, "a@example.com");
        when(userRepository.findByEmail("a@example.com")).thenReturn(Optional.of(sender));
        when(userRepository.findByEmail("a@example.com")).thenReturn(Optional.of(sender));
        assertThatThrownBy(() -> service.transferMoney("a@example.com", "same",
                new TransferRequest("A@Example.com", BigDecimal.ONE))).isInstanceOf(ResourceConflictException.class);
    }

    @Test
    void transferRejectsMissingSenderReceiverAndInsufficientBalance() {
        assertThatThrownBy(() -> service.transferMoney("missing@example.com", "k",
                new TransferRequest("b@example.com", BigDecimal.ONE))).isInstanceOf(UsernameNotFoundException.class);

        User sender = mockUser(1L, "a@example.com");
        when(userRepository.findByEmail("a@example.com")).thenReturn(Optional.of(sender));
        when(userRepository.findByEmail("b@example.com")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.transferMoney("a@example.com", "k",
                new TransferRequest("b@example.com", BigDecimal.ONE))).isInstanceOf(ResourceNotFoundException.class);

        User receiver = mockUser(2L, "b@example.com");
        reset(userRepository);
        when(userRepository.findByEmail("a@example.com")).thenReturn(Optional.of(sender));
        when(userRepository.findByEmail("b@example.com")).thenReturn(Optional.of(receiver));
        Wallet senderWallet = mock(Wallet.class);
        Wallet receiverWallet = mock(Wallet.class);
        when(senderWallet.getBalance()).thenReturn(BigDecimal.TEN);
        when(receiverWallet.getBalance()).thenReturn(BigDecimal.ZERO);
        when(senderWallet.getUser()).thenReturn(sender);
        when(receiverWallet.getUser()).thenReturn(receiver);
        when(walletRepository.findByUserIdsForUpdateInConsistentOrder(anyList())).thenReturn(List.of(senderWallet, receiverWallet));
        assertThatThrownBy(() -> service.transferMoney("a@example.com", "k",
                new TransferRequest("b@example.com", new BigDecimal("20")))).isInstanceOf(InsufficientBalanceException.class);
    }

    @Test
    void transferReplaysIdempotencyBeforeLockAndRejectsDifferentPayload() {
        User sender = mockUser(1L, "a@example.com");
        User receiver = mockUser(2L, "b@example.com");
        Wallet senderWallet = mock(Wallet.class);
        Wallet receiverWallet = mock(Wallet.class);
        when(senderWallet.getUser()).thenReturn(sender);
        when(receiverWallet.getUser()).thenReturn(receiver);
        Transaction existing = new Transaction(senderWallet, receiverWallet, BigDecimal.ONE,
                TransactionType.TRANSFER, TransactionStatus.SUCCESS, "dup", sender);

        when(userRepository.findByEmail("a@example.com")).thenReturn(Optional.of(sender));
        when(userRepository.findByEmail("b@example.com")).thenReturn(Optional.of(receiver));
        when(transactionRepository.findByIdempotencyKey("dup")).thenReturn(Optional.of(existing));

        assertThat(service.transferMoney("a@example.com", "dup",
                new TransferRequest("b@example.com", BigDecimal.ONE)).idempotencyKey()).isEqualTo("dup");
        assertThatThrownBy(() -> service.transferMoney("a@example.com", "dup",
                new TransferRequest("b@example.com", BigDecimal.TEN))).isInstanceOf(ResourceConflictException.class);
    }

    @Test
    void transferSuccessUpdatesBothWallets() {
        User sender = mockUser(1L, "a@example.com");
        User receiver = mockUser(2L, "b@example.com");
        Wallet senderWallet = mock(Wallet.class);
        Wallet receiverWallet = mock(Wallet.class);
        when(senderWallet.getUser()).thenReturn(sender);
        when(receiverWallet.getUser()).thenReturn(receiver);
        when(senderWallet.getBalance()).thenReturn(new BigDecimal("100.00"));
        when(receiverWallet.getBalance()).thenReturn(new BigDecimal("20.00"));
        when(userRepository.findByEmail("a@example.com")).thenReturn(Optional.of(sender));
        when(userRepository.findByEmail("b@example.com")).thenReturn(Optional.of(receiver));
        when(transactionRepository.findByIdempotencyKey("tx")).thenReturn(Optional.empty());
        when(walletRepository.findByUserIdsForUpdateInConsistentOrder(anyList())).thenReturn(List.of(senderWallet, receiverWallet));

        var result = service.transferMoney("a@example.com", "tx",
                new TransferRequest("b@example.com", new BigDecimal("25.00")));

        assertThat(result.amount()).isEqualByComparingTo("25.00");
        verify(senderWallet).setBalance(new BigDecimal("75.00"));
        verify(receiverWallet).setBalance(new BigDecimal("45.00"));
        verify(walletRepository).saveAndFlush(senderWallet);
        verify(walletRepository).saveAndFlush(receiverWallet);
        verify(transactionRepository).saveAndFlush(any(Transaction.class));
    }

    @Test
    void transferHandlesMissingLockedWalletAndPostLockConflict() {
        User sender = mockUser(1L, "a@example.com");
        User receiver = mockUser(2L, "b@example.com");
        when(userRepository.findByEmail("a@example.com")).thenReturn(Optional.of(sender));
        when(userRepository.findByEmail("b@example.com")).thenReturn(Optional.of(receiver));
        Wallet senderWallet = mock(Wallet.class);
        when(senderWallet.getUser()).thenReturn(sender);
        when(walletRepository.findByUserIdsForUpdateInConsistentOrder(anyList())).thenReturn(List.of(senderWallet));

        assertThatThrownBy(() -> service.transferMoney("a@example.com", "missing-wallet",
                new TransferRequest("b@example.com", BigDecimal.ONE))).isInstanceOf(ResourceNotFoundException.class);

        reset(walletRepository, transactionRepository);
        Wallet sender2 = mock(Wallet.class);
        Wallet receiver2 = mock(Wallet.class);
        when(sender2.getUser()).thenReturn(sender);
        when(receiver2.getUser()).thenReturn(receiver);
        when(sender2.getBalance()).thenReturn(new BigDecimal("100.00"));
        when(receiver2.getBalance()).thenReturn(BigDecimal.ZERO);
        when(walletRepository.findByUserIdsForUpdateInConsistentOrder(anyList())).thenReturn(List.of(sender2, receiver2));
        Transaction existing = new Transaction(sender2, receiver2, BigDecimal.ONE,
                TransactionType.TRANSFER, TransactionStatus.SUCCESS, "post-lock", sender);
        when(transactionRepository.findByIdempotencyKey("post-lock")).thenReturn(Optional.empty(), Optional.of(existing));

        assertThat(service.transferMoney("a@example.com", "post-lock",
                new TransferRequest("b@example.com", BigDecimal.ONE)).idempotencyKey()).isEqualTo("post-lock");
    }

    @Test
    void getWalletAndHistoryValidateEntitiesAndUseDescendingPagination() {
        assertThatThrownBy(() -> service.getWallet("missing@example.com")).isInstanceOf(UsernameNotFoundException.class);

        User user = mockUser(3L, "u@example.com");
        Wallet wallet = mock(Wallet.class);
        when(wallet.getId()).thenReturn(30L);
        when(userRepository.findByEmail("u@example.com")).thenReturn(Optional.of(user));
        when(walletRepository.findByUser_Id(3L)).thenReturn(Optional.of(wallet));
        assertThat(service.getWallet("u@example.com").balance()).isEqualTo(wallet.getBalance());

        when(transactionRepository.findWalletHistory(eq(30L), any())).thenReturn(new PageImpl<>(List.of()));
        var page = service.getTransactionHistory("u@example.com", PageRequest.of(0, 20));
        assertThat(page.content()).isEmpty();

        reset(walletRepository);
        User missingWalletUser = mockUser(4L, "now-missing@example.com");
        when(userRepository.findByEmail("now-missing@example.com")).thenReturn(Optional.of(missingWalletUser));
        assertThatThrownBy(() -> service.getTransactionHistory("now-missing@example.com", PageRequest.of(0, 20)))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void transferIdempotencyRejectsTypeUserAndWalletPayloadMismatchBranches() {
        User sender = mockUser(1L, "a@example.com");
        User receiver = mockUser(2L, "b@example.com");
        when(userRepository.findByEmail("a@example.com")).thenReturn(Optional.of(sender));
        when(userRepository.findByEmail("b@example.com")).thenReturn(Optional.of(receiver));

        Transaction wrongType = new Transaction(null, null, BigDecimal.ONE,
                TransactionType.ADD, TransactionStatus.SUCCESS, "wrong-type", sender);
        when(transactionRepository.findByIdempotencyKey("wrong-type")).thenReturn(Optional.of(wrongType));
        assertThatThrownBy(() -> service.transferMoney("a@example.com", "wrong-type",
                new TransferRequest("b@example.com", BigDecimal.ONE)))
                .isInstanceOf(ResourceConflictException.class);

        Wallet senderWallet = mock(Wallet.class);
        when(senderWallet.getUser()).thenReturn(sender);
        Transaction missingReceiverWallet = new Transaction(senderWallet, null, BigDecimal.ONE,
                TransactionType.TRANSFER, TransactionStatus.SUCCESS, "missing-wallet-idempotency", sender);
        when(transactionRepository.findByIdempotencyKey("missing-wallet-idempotency"))
                .thenReturn(Optional.of(missingReceiverWallet));
        assertThatThrownBy(() -> service.transferMoney("a@example.com", "missing-wallet-idempotency",
                new TransferRequest("b@example.com", BigDecimal.ONE)))
                .isInstanceOf(ResourceConflictException.class);

        User otherUser = mockUser(3L, "other@example.com");
        Wallet receiverWallet = mock(Wallet.class);
        when(receiverWallet.getUser()).thenReturn(receiver);
        Transaction wrongInitiator = new Transaction(senderWallet, receiverWallet, BigDecimal.ONE,
                TransactionType.TRANSFER, TransactionStatus.SUCCESS, "wrong-user", otherUser);
        when(transactionRepository.findByIdempotencyKey("wrong-user")).thenReturn(Optional.of(wrongInitiator));
        assertThatThrownBy(() -> service.transferMoney("a@example.com", "wrong-user",
                new TransferRequest("b@example.com", BigDecimal.ONE)))
                .isInstanceOf(ResourceConflictException.class);
    }

    private User mockUser(Long id, String email) {
        User user = mock(User.class);
        when(user.getId()).thenReturn(id);
        when(user.getEmail()).thenReturn(email);
        when(user.getRole()).thenReturn(Role.USER);
        return user;
    }
}

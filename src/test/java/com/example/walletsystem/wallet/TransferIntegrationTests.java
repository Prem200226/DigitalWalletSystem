package com.example.walletsystem.wallet;

import com.example.walletsystem.dto.wallet.TransferRequest;
import com.example.walletsystem.entity.User;
import com.example.walletsystem.entity.Wallet;
import com.example.walletsystem.enums.Role;
import com.example.walletsystem.exception.InsufficientBalanceException;
import com.example.walletsystem.exception.ResourceConflictException;
import com.example.walletsystem.exception.ResourceNotFoundException;
import com.example.walletsystem.repository.TransactionRepository;
import com.example.walletsystem.repository.UserRepository;
import com.example.walletsystem.repository.WalletRepository;
import com.example.walletsystem.service.WalletService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class TransferIntegrationTests {

    @Autowired private WalletService walletService;
    @Autowired private UserRepository userRepository;
    @Autowired private WalletRepository walletRepository;
    @Autowired private TransactionRepository transactionRepository;

    private User sender;
    private User receiver;

    @BeforeEach
    void setUp() {
        transactionRepository.deleteAll();
        walletRepository.deleteAll();
        userRepository.deleteAll();

        sender = userRepository.save(new User("sender-transfer@example.com", "x", Role.USER));
        receiver = userRepository.save(new User("receiver-transfer@example.com", "x", Role.USER));

        Wallet senderWallet = new Wallet(sender);
        senderWallet.setBalance(new BigDecimal("1000.00"));
        sender.setWallet(senderWallet);

        Wallet receiverWallet = new Wallet(receiver);
        receiverWallet.setBalance(new BigDecimal("200.00"));
        receiver.setWallet(receiverWallet);

        walletRepository.saveAndFlush(senderWallet);
        walletRepository.saveAndFlush(receiverWallet);
    }

    @Test
    void successfulTransferAndConservedTotalMoney() {
        walletService.transferMoney(sender.getEmail(), "transfer-success",
                new TransferRequest(receiver.getEmail(), new BigDecimal("500.00")));

        assertThat(wallet(sender).getBalance()).isEqualByComparingTo("500.00");
        assertThat(wallet(receiver).getBalance()).isEqualByComparingTo("700.00");
        assertThat(totalMoney()).isEqualByComparingTo("1200.00");
        assertThat(transactionRepository.findAll()).hasSize(1);
    }

    @Test
    void insufficientBalanceRollsBack() {
        assertThatThrownBy(() -> walletService.transferMoney(sender.getEmail(), "insufficient",
                new TransferRequest(receiver.getEmail(), new BigDecimal("1500.00"))))
                .isInstanceOf(InsufficientBalanceException.class);

        assertThat(wallet(sender).getBalance()).isEqualByComparingTo("1000.00");
        assertThat(wallet(receiver).getBalance()).isEqualByComparingTo("200.00");
        assertThat(transactionRepository.findAll()).isEmpty();
    }

    @Test
    void invalidReceiverAndSameUserAreRejected() {
        assertThatThrownBy(() -> walletService.transferMoney(sender.getEmail(), "invalid",
                new TransferRequest("missing@example.com", new BigDecimal("100.00"))))
                .isInstanceOf(ResourceNotFoundException.class);

        assertThatThrownBy(() -> walletService.transferMoney(sender.getEmail(), "same-user",
                new TransferRequest(sender.getEmail(), new BigDecimal("100.00"))))
                .isInstanceOf(ResourceConflictException.class);

        assertThat(totalMoney()).isEqualByComparingTo("1200.00");
    }

    @Test
    void duplicateRequestReturnsOriginalAndDifferentPayloadConflicts() {
        var first = walletService.transferMoney(sender.getEmail(), "duplicate-transfer",
                new TransferRequest(receiver.getEmail(), new BigDecimal("100.00")));
        var second = walletService.transferMoney(sender.getEmail(), "duplicate-transfer",
                new TransferRequest(receiver.getEmail(), new BigDecimal("100.00")));

        assertThat(second.id()).isEqualTo(first.id());
        assertThat(wallet(sender).getBalance()).isEqualByComparingTo("900.00");

        assertThatThrownBy(() -> walletService.transferMoney(sender.getEmail(), "duplicate-transfer",
                new TransferRequest(receiver.getEmail(), new BigDecimal("101.00"))))
                .isInstanceOf(ResourceConflictException.class);
    }

    @Test
    void concurrentDuplicateTransfersAddOneTransaction() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        Future<?> a = executor.submit(() -> concurrentTransfer(ready, start, "concurrent-key"));
        Future<?> b = executor.submit(() -> concurrentTransfer(ready, start, "concurrent-key"));
        ready.await();
        start.countDown();
        a.get();
        b.get();
        executor.shutdown();

        assertThat(wallet(sender).getBalance()).isEqualByComparingTo("850.00");
        assertThat(wallet(receiver).getBalance()).isEqualByComparingTo("350.00");
        assertThat(totalMoney()).isEqualByComparingTo("1200.00");
        assertThat(transactionRepository.findAll()).hasSize(1);
    }

    @Test
    void concurrentTransfersOnSameWalletsAreSerializedAndPreserveMoney() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        Future<?> a = executor.submit(() -> {
            ready.countDown();
            try {
                start.await();
                walletService.transferMoney(sender.getEmail(), "key-a",
                        new TransferRequest(receiver.getEmail(), new BigDecimal("100.00")));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new RuntimeException(e);
            }
        });
        Future<?> b = executor.submit(() -> {
            ready.countDown();
            try {
                start.await();
                Thread.sleep(100);
                walletService.transferMoney(sender.getEmail(), "key-b",
                        new TransferRequest(receiver.getEmail(), new BigDecimal("100.00")));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new RuntimeException(e);
            }
        });
        ready.await();
        start.countDown();
        a.get();
        b.get();
        executor.shutdown();

        assertThat(wallet(sender).getBalance()).isEqualByComparingTo("800.00");
        assertThat(wallet(receiver).getBalance()).isEqualByComparingTo("400.00");
        assertThat(totalMoney()).isEqualByComparingTo("1200.00");
        assertThat(transactionRepository.findAll()).hasSize(2);
    }

    private void concurrentTransfer(CountDownLatch ready, CountDownLatch start, String key) {
        ready.countDown();
        try {
            start.await();
            walletService.transferMoney(sender.getEmail(), key,
                    new TransferRequest(receiver.getEmail(), new BigDecimal("150.00")));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException(e);
        }
    }

    private Wallet wallet(User user) {
        return walletRepository.findByUser_Id(user.getId()).orElseThrow();
    }

    private BigDecimal totalMoney() {
        return wallet(sender).getBalance().add(wallet(receiver).getBalance());
    }
}
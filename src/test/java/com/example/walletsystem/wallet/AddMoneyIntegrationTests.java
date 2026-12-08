package com.example.walletsystem.wallet;

import com.example.walletsystem.dto.wallet.AddMoneyRequest;
import com.example.walletsystem.entity.User;
import com.example.walletsystem.entity.Wallet;
import com.example.walletsystem.enums.Role;
import com.example.walletsystem.repository.TransactionRepository;
import com.example.walletsystem.repository.UserRepository;
import com.example.walletsystem.repository.WalletRepository;
import com.example.walletsystem.security.JwtService;
import com.example.walletsystem.service.WalletService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.math.BigDecimal;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
class AddMoneyIntegrationTests {

    @Autowired private WebApplicationContext context;
    @Autowired private JwtService jwtService;
    @Autowired private UserRepository userRepository;
    @Autowired private WalletRepository walletRepository;
    @Autowired private TransactionRepository transactionRepository;
    @Autowired private WalletService walletService;

    private MockMvc mockMvc;
    private User user;
    private String token;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        transactionRepository.deleteAll();
        walletRepository.deleteAll();
        userRepository.deleteAll();

        user = userRepository.save(new User("wallet-add@example.com", "encoded", Role.USER));
        Wallet wallet = new Wallet(user);
        user.setWallet(wallet);
        walletRepository.saveAndFlush(wallet);
        token = jwtService.generateToken(user.getEmail(), user.getId(), Role.USER.name());
    }

    @Test
    void successfulDuplicateAndConflictRequestsAndBalanceCorrectness() throws Exception {
        mockMvc.perform(post("/wallet/add")
                        .header("Authorization", "Bearer " + token)
                        .header("Idempotency-Key", "add-key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":1000}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/wallet/add")
                        .header("Authorization", "Bearer " + token)
                        .header("Idempotency-Key", "add-key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":1000}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/wallet/add")
                        .header("Authorization", "Bearer " + token)
                        .header("Idempotency-Key", "add-key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":500}"))
                .andExpect(status().isConflict());

        assertThat(walletRepository.findByUser_Id(user.getId()).orElseThrow().getBalance())
                .isEqualByComparingTo("1000.00");
        assertThat(transactionRepository.findAll()).hasSize(1);
    }

    @Test
    void missingAndNonPositiveAmountsReturnBadRequest() throws Exception {
        mockMvc.perform(post("/wallet/add")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":100}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/wallet/add")
                        .header("Authorization", "Bearer " + token)
                        .header("Idempotency-Key", "zero-key")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":0}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/wallet/add")
                        .header("Authorization", "Bearer " + token)
                        .header("Idempotency-Key", "negative-key")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":-10}"))
                .andExpect(status().isBadRequest());

        assertThat(walletRepository.findByUser_Id(user.getId()).orElseThrow().getBalance())
                .isEqualByComparingTo(BigDecimal.ZERO.setScale(2));
    }

    @Test
    void simultaneousDuplicateRequestsAddOnlyOnce() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        Future<?> first = executor.submit(() -> runConcurrentAdd(ready, start, "parallel-key"));
        Future<?> second = executor.submit(() -> runConcurrentAdd(ready, start, "parallel-key"));
        ready.await();
        start.countDown();

        first.get();
        second.get();
        executor.shutdown();

        assertThat(walletRepository.findByUser_Id(user.getId()).orElseThrow().getBalance())
                .isEqualByComparingTo("75.00");
        assertThat(transactionRepository.findAll()).hasSize(1);
    }

    private void runConcurrentAdd(CountDownLatch ready, CountDownLatch start, String key) {
        ready.countDown();
        try {
            start.await();
            walletService.addMoney(user.getEmail(), key,
                    new AddMoneyRequest(new BigDecimal("75.00")));
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new RuntimeException(exception);
        }
    }
}

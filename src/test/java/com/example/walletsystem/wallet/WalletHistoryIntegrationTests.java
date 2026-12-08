package com.example.walletsystem.wallet;

import com.example.walletsystem.entity.Transaction;
import com.example.walletsystem.entity.User;
import com.example.walletsystem.entity.Wallet;
import com.example.walletsystem.enums.Role;
import com.example.walletsystem.enums.TransactionStatus;
import com.example.walletsystem.enums.TransactionType;
import com.example.walletsystem.repository.TransactionRepository;
import com.example.walletsystem.repository.UserRepository;
import com.example.walletsystem.repository.WalletRepository;
import com.example.walletsystem.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.math.BigDecimal;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
class WalletHistoryIntegrationTests {

    @Autowired private WebApplicationContext context;
    @Autowired private JwtService jwtService;
    @Autowired private UserRepository userRepository;
    @Autowired private WalletRepository walletRepository;
    @Autowired private TransactionRepository transactionRepository;

    private MockMvc mockMvc;
    private User firstUser;
    private User secondUser;
    private String firstToken;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        transactionRepository.deleteAll();
        walletRepository.deleteAll();
        userRepository.deleteAll();

        firstUser = userRepository.save(new User("history-one@example.com", "encoded", Role.USER));
        secondUser = userRepository.save(new User("history-two@example.com", "encoded", Role.USER));

        Wallet firstWallet = new Wallet(firstUser);
        firstWallet.setBalance(new BigDecimal("500.00"));
        firstUser.setWallet(firstWallet);
        walletRepository.saveAndFlush(firstWallet);

        Wallet secondWallet = new Wallet(secondUser);
        secondWallet.setBalance(new BigDecimal("300.00"));
        secondUser.setWallet(secondWallet);
        walletRepository.saveAndFlush(secondWallet);

        for (int i = 1; i <= 3; i++) {
            transactionRepository.saveAndFlush(new Transaction(
                    null,
                    firstWallet,
                    new BigDecimal(i * 10).setScale(2),
                    TransactionType.ADD,
                    TransactionStatus.SUCCESS,
                    "history-key-" + i,
                    firstUser));
        }

        transactionRepository.saveAndFlush(new Transaction(
                secondWallet,
                firstWallet,
                new BigDecimal("25.00"),
                TransactionType.TRANSFER,
                TransactionStatus.SUCCESS,
                "other-user-key",
                secondUser));

        firstToken = jwtService.generateToken(firstUser.getEmail(), firstUser.getId(), Role.USER.name());
    }

    @Test
    void retrievesAuthenticatedWallet() throws Exception {
        mockMvc.perform(get("/wallet")
                        .header("Authorization", "Bearer " + firstToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(500.00));
    }

    @Test
    void returnsOnlyAuthenticatedUsersTransactionsWithPagination() throws Exception {
        mockMvc.perform(get("/wallet/transactions?page=0&size=2")
                        .header("Authorization", "Bearer " + firstToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalElements").value(4))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content.length()").value(2));

        mockMvc.perform(get("/wallet/transactions?page=1&size=2")
                        .header("Authorization", "Bearer " + firstToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.content.length()").value(2));
    }

    @Test
    void walletAndHistoryRequireAuthorization() throws Exception {
        mockMvc.perform(get("/wallet")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/wallet/transactions")).andExpect(status().isUnauthorized());
    }

    @Test
    void otherUserTransactionCannotBeReturnedAsSoleHistory() throws Exception {
        String secondToken = jwtService.generateToken(secondUser.getEmail(), secondUser.getId(), Role.USER.name());

        mockMvc.perform(get("/wallet/transactions")
                        .header("Authorization", "Bearer " + secondToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));
    }
}

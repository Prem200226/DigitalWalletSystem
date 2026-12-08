package com.example.walletsystem.admin;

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
class AdminIntegrationTests {

    @Autowired private WebApplicationContext context;
    @Autowired private JwtService jwtService;
    @Autowired private UserRepository userRepository;
    @Autowired private WalletRepository walletRepository;
    @Autowired private TransactionRepository transactionRepository;

    private MockMvc mockMvc;
    private String adminToken;
    private String userToken;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        transactionRepository.deleteAll();
        walletRepository.deleteAll();
        userRepository.deleteAll();

        User admin = userRepository.save(new User("admin-phase9@example.com", "encoded", Role.ADMIN));
        Wallet adminWallet = new Wallet(admin);
        adminWallet.setBalance(new BigDecimal("100.00"));
        admin.setWallet(adminWallet);
        walletRepository.saveAndFlush(adminWallet);

        User user = userRepository.save(new User("user-phase9@example.com", "encoded", Role.USER));
        Wallet userWallet = new Wallet(user);
        userWallet.setBalance(new BigDecimal("250.00"));
        user.setWallet(userWallet);
        walletRepository.saveAndFlush(userWallet);

        for (int i = 1; i <= 3; i++) {
            transactionRepository.saveAndFlush(new Transaction(
                    null,
                    userWallet,
                    new BigDecimal(i * 10).setScale(2),
                    TransactionType.ADD,
                    TransactionStatus.SUCCESS,
                    "admin-test-key-" + i,
                    user));
        }

        adminToken = jwtService.generateToken(admin.getEmail(), admin.getId(), Role.ADMIN.name());
        userToken = jwtService.generateToken(user.getEmail(), user.getId(), Role.USER.name());
    }

    @Test
    void adminCanRetrieveAllWalletsWithPagination() throws Exception {
        mockMvc.perform(get("/admin/wallets?page=0&size=1")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(1))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].password").doesNotExist());
    }

    @Test
    void adminCanRetrieveAllTransactions() throws Exception {
        mockMvc.perform(get("/admin/transactions?page=0&size=2")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content.length()").value(2));
    }

    @Test
    void userReceivesForbiddenForAdminEndpoints() throws Exception {
        mockMvc.perform(get("/admin/wallets")
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/admin/transactions")
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void unauthenticatedUserReceivesUnauthorized() throws Exception {
        mockMvc.perform(get("/admin/wallets")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/admin/transactions")).andExpect(status().isUnauthorized());
    }
}

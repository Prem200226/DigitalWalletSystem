package com.example.walletsystem.security;

import com.example.walletsystem.entity.User;
import com.example.walletsystem.enums.Role;
import com.example.walletsystem.repository.TransactionRepository;
import com.example.walletsystem.repository.UserRepository;
import com.example.walletsystem.repository.WalletRepository;
import io.jsonwebtoken.ExpiredJwtException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
class JwtSecurityIntegrationTests {

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private WalletRepository walletRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
                .apply(springSecurity())
                .build();
        transactionRepository.deleteAll();
        walletRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void publicAuthEndpointsPermitAnonymousRequests() throws Exception {
        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"public@example.com\",\"password\":\"password123\"}"))
                .andExpect(status().isCreated());
    }

    @Test
    void protectedRouteWithoutJwtReturnsUnauthorized() throws Exception {
        mockMvc.perform(get("/wallet"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void invalidJwtReturnsUnauthorized() throws Exception {
        mockMvc.perform(get("/wallet")
                        .header("Authorization", "Bearer invalid.jwt.token"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void userJwtCanReachUserWalletRouteButNotAdminRoute() throws Exception {
        String token = registerAndLogin("user-security@example.com", "password123");

        mockMvc.perform(get("/wallet")
                        .header("Authorization", "Bearer " + token))
                .andExpect(result -> assertThat(result.getResponse().getStatus())
                        .isNotIn(401, 403));

        mockMvc.perform(get("/admin/wallets")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminJwtCanReachAdminRouteButNotUserWalletRoute() throws Exception {
        String token = registerAndLogin("admin-security@example.com", "password123");
        User admin = userRepository.findByEmail("admin-security@example.com").orElseThrow();
        admin.setRole(Role.ADMIN);
        userRepository.saveAndFlush(admin);

        String adminToken = jwtService.generateToken(admin.getEmail(), admin.getId(), Role.ADMIN.name());

        mockMvc.perform(get("/admin/wallets")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(result -> assertThat(result.getResponse().getStatus())
                        .isNotIn(401, 403));

        mockMvc.perform(get("/wallet")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void expiredJwtIsRejected() {
        JwtService expiredTokenService = new JwtService(
                "test-secret-key-that-must-be-at-least-32-characters",
                -1000);
        String expiredToken = expiredTokenService.generateToken(
                "expired@example.com", 1L, "USER");

        assertThatThrownBy(() -> expiredTokenService.parseToken(expiredToken))
                .isInstanceOf(ExpiredJwtException.class);
    }

    private String registerAndLogin(String email, String password) throws Exception {
        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isCreated());

        MvcResult loginResult = mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andReturn();

        String jsonResponse = loginResult.getResponse().getContentAsString();
        Matcher matcher = Pattern.compile("\"token\":\"([^\"]+)\"").matcher(jsonResponse);
        if (matcher.find()) {
            return matcher.group(1);
        } else {
            throw new IllegalArgumentException("JWT token not found in the response");
        }
    }
}
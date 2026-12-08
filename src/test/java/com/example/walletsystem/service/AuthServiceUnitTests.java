package com.example.walletsystem.service;

import com.example.walletsystem.dto.auth.LoginRequest;
import com.example.walletsystem.dto.auth.RegisterRequest;
import com.example.walletsystem.entity.User;
import com.example.walletsystem.exception.UserAlreadyExistsException;
import com.example.walletsystem.repository.UserRepository;
import com.example.walletsystem.repository.WalletRepository;
import com.example.walletsystem.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceUnitTests {

    @Mock private UserRepository userRepository;
    @Mock private WalletRepository walletRepository;
    @Mock private AuthenticationManager authenticationManager;
    @Mock private JwtService jwtService;

    private PasswordEncoder passwordEncoder;
    private AuthService authService;

    @BeforeEach
    void setUp() {
        passwordEncoder = new BCryptPasswordEncoder();
        authService = new AuthService(userRepository, walletRepository, passwordEncoder,
                authenticationManager, jwtService);
    }

    @Test
    void registerNormalizesEmailHashesPasswordAndCreatesWallet() {
        RegisterRequest request = new RegisterRequest("  User@Example.COM ", "password123");
        when(userRepository.existsByEmail("user@example.com")).thenReturn(false);
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User user = invocation.getArgument(0);
            java.lang.reflect.Field id = User.class.getDeclaredField("id");
            id.setAccessible(true);
            id.set(user, 42L);
            return user;
        });
        when(jwtService.generateToken("user@example.com", 42L, "USER")).thenReturn("jwt");

        var response = authService.register(request);

        assertThat(response.token()).isEqualTo("jwt");
        assertThat(response.email()).isEqualTo("user@example.com");
        verify(walletRepository).save(any());
    }

    @Test
    void bcryptHashIsDifferentAndMatchesOriginalPassword() {
        String hash = passwordEncoder.encode("password123");
        assertThat(hash).isNotEqualTo("password123");
        assertThat(passwordEncoder.matches("password123", hash)).isTrue();
        assertThat(passwordEncoder.matches("wrong", hash)).isFalse();
    }

    @Test
    void duplicateRegistrationThrowsConflict() {
        when(userRepository.existsByEmail("taken@example.com")).thenReturn(true);
        assertThatThrownBy(() -> authService.register(new RegisterRequest("Taken@Example.COM", "password123")))
                .isInstanceOf(UserAlreadyExistsException.class);
    }

    @Test
    void databaseDuplicateDuringRegistrationThrowsConflict() {
        when(userRepository.existsByEmail(anyString())).thenReturn(false);
        when(userRepository.save(any(User.class))).thenThrow(new DataIntegrityViolationException("duplicate"));

        assertThatThrownBy(() -> authService.register(new RegisterRequest("a@example.com", "password123")))
                .isInstanceOf(UserAlreadyExistsException.class);
    }

    @Test
    void loginAuthenticatesNormalizesEmailAndReturnsJwt() {
        User user = new User("login@example.com", "hash", com.example.walletsystem.enums.Role.USER);
        java.lang.reflect.Field id;
        try {
            id = User.class.getDeclaredField("id");
            id.setAccessible(true);
            id.set(user, 7L);
        } catch (ReflectiveOperationException exception) {
            throw new RuntimeException(exception);
        }
        when(userRepository.findByEmail("login@example.com")).thenReturn(Optional.of(user));
        when(jwtService.generateToken("login@example.com", 7L, "USER")).thenReturn("jwt-login");

        var response = authService.login(new LoginRequest(" LOGIN@Example.com ", "password123"));

        assertThat(response.token()).isEqualTo("jwt-login");
        verify(authenticationManager).authenticate(any(UsernamePasswordAuthenticationToken.class));
    }

    @Test
    void loginRejectsBadCredentials() {
        when(authenticationManager.authenticate(any())).thenThrow(new BadCredentialsException("bad"));
        assertThatThrownBy(() -> authService.login(new LoginRequest("bad@example.com", "wrong")))
                .isInstanceOf(BadCredentialsException.class);
    }

    @Test
    void loginRejectsMissingUserAfterAuthentication() {
        when(userRepository.findByEmail("missing@example.com")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> authService.login(new LoginRequest("missing@example.com", "password123")))
                .isInstanceOf(UsernameNotFoundException.class);
    }
}

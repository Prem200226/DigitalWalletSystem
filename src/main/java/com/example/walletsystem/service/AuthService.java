package com.example.walletsystem.service;

import com.example.walletsystem.dto.auth.AuthResponse;
import com.example.walletsystem.dto.auth.LoginRequest;
import com.example.walletsystem.dto.auth.RegisterRequest;
import com.example.walletsystem.entity.User;
import com.example.walletsystem.entity.Wallet;
import com.example.walletsystem.enums.Role;
import com.example.walletsystem.exception.ResourceConflictException;
import com.example.walletsystem.exception.UserAlreadyExistsException;
import com.example.walletsystem.repository.UserRepository;
import com.example.walletsystem.repository.WalletRepository;
import com.example.walletsystem.security.JwtService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final WalletRepository walletRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;

    public AuthService(UserRepository userRepository,
                       WalletRepository walletRepository,
                       PasswordEncoder passwordEncoder,
                       AuthenticationManager authenticationManager,
                       JwtService jwtService) {
        this.userRepository = userRepository;
        this.walletRepository = walletRepository;
        this.passwordEncoder = passwordEncoder;
        this.authenticationManager = authenticationManager;
        this.jwtService = jwtService;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String email = normalizeEmail(request.email());

        if (userRepository.existsByEmail(email)) {
            throw new UserAlreadyExistsException("Email is already registered");
        }

        User user = new User(email,
                passwordEncoder.encode(request.password()),
                Role.USER);

        try {
            User savedUser = userRepository.save(user);
            Wallet wallet = new Wallet(savedUser);
            savedUser.setWallet(wallet);
            walletRepository.save(wallet);

            String token = jwtService.generateToken(
                    savedUser.getEmail(),
                    savedUser.getId(),
                    savedUser.getRole().name());

            return AuthResponse.bearer(token, savedUser.getId(),
                    savedUser.getEmail(), savedUser.getRole().name());
        } catch (DataIntegrityViolationException exception) {
            throw new UserAlreadyExistsException("Email is already registered");
        }
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        String email = normalizeEmail(request.email());

        authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(email, request.password()));

        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new org.springframework.security.core.userdetails.
                        UsernameNotFoundException("User not found"));

        String token = jwtService.generateToken(
                user.getEmail(),
                user.getId(),
                user.getRole().name());

        return AuthResponse.bearer(token, user.getId(),
                user.getEmail(), user.getRole().name());
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase(java.util.Locale.ROOT);
    }
}


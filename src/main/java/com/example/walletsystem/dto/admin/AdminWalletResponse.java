package com.example.walletsystem.dto.admin;

import com.example.walletsystem.entity.Wallet;

import java.math.BigDecimal;

public record AdminWalletResponse(
        Long walletId,
        Long userId,
        String email,
        String role,
        BigDecimal balance
) {
    public static AdminWalletResponse from(Wallet wallet) {
        return new AdminWalletResponse(
                wallet.getId(),
                wallet.getUser().getId(),
                wallet.getUser().getEmail(),
                wallet.getUser().getRole().name(),
                wallet.getBalance()
        );
    }
}

package com.example.walletsystem.dto.wallet;

import com.example.walletsystem.entity.Wallet;

import java.math.BigDecimal;

public record WalletResponse(
        Long id,
        BigDecimal balance
) {
    public static WalletResponse from(Wallet wallet) {
        return new WalletResponse(wallet.getId(), wallet.getBalance());
    }
}

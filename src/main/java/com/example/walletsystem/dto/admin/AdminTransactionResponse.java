package com.example.walletsystem.dto.admin;

import com.example.walletsystem.entity.Transaction;

import java.math.BigDecimal;
import java.time.Instant;

public record AdminTransactionResponse(
        Long id,
        Long fromWalletId,
        Long toWalletId,
        Long initiatingUserId,
        String initiatingUserEmail,
        BigDecimal amount,
        String type,
        String status,
        String idempotencyKey,
        Instant createdAt
) {
    public static AdminTransactionResponse from(Transaction transaction) {
        return new AdminTransactionResponse(
                transaction.getId(),
                transaction.getFromWallet() == null ? null : transaction.getFromWallet().getId(),
                transaction.getToWallet() == null ? null : transaction.getToWallet().getId(),
                transaction.getInitiatingUser().getId(),
                transaction.getInitiatingUser().getEmail(),
                transaction.getAmount(),
                transaction.getType().name(),
                transaction.getStatus().name(),
                transaction.getIdempotencyKey(),
                transaction.getCreatedAt()
        );
    }
}

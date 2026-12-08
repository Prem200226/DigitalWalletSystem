package com.example.walletsystem.dto.wallet;

import com.example.walletsystem.entity.Transaction;

import java.math.BigDecimal;
import java.time.Instant;

public record TransactionResponse(
        Long id,
        BigDecimal amount,
        String type,
        String status,
        String idempotencyKey,
        Instant createdAt
) {
    public static TransactionResponse from(Transaction transaction) {
        return new TransactionResponse(
                transaction.getId(),
                transaction.getAmount(),
                transaction.getType().name(),
                transaction.getStatus().name(),
                transaction.getIdempotencyKey(),
                transaction.getCreatedAt()
        );
    }
}

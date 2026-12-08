package com.example.walletsystem.entity;

import com.example.walletsystem.enums.TransactionStatus;
import com.example.walletsystem.enums.TransactionType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "transactions", indexes = {
        @Index(name = "idx_transaction_initiating_user", columnList = "initiating_user_id"),
        @Index(name = "idx_transaction_from_wallet", columnList = "from_wallet_id"),
        @Index(name = "idx_transaction_to_wallet", columnList = "to_wallet_id"),
        @Index(name = "idx_transaction_created_at", columnList = "created_at")
}, uniqueConstraints = {
        @jakarta.persistence.UniqueConstraint(
                name = "uk_transaction_idempotency_key",
                columnNames = "idempotency_key")
})
public class Transaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "from_wallet_id")
    private Wallet fromWallet;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "to_wallet_id")
    private Wallet toWallet;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TransactionType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TransactionStatus status;

    @Column(name = "idempotency_key", nullable = false, updatable = false,
            unique = true, length = 128)
    private String idempotencyKey;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "initiating_user_id", nullable = false)
    private User initiatingUser;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Transaction() {
    }

    public Transaction(Wallet fromWallet, Wallet toWallet, BigDecimal amount,
                       TransactionType type, TransactionStatus status,
                       String idempotencyKey, User initiatingUser) {
        this.fromWallet = fromWallet;
        this.toWallet = toWallet;
        this.amount = amount == null ? null : amount.setScale(2);
        this.type = type;
        this.status = status;
        this.idempotencyKey = idempotencyKey;
        this.initiatingUser = initiatingUser;
    }

    @PrePersist
    void setCreatedAtBeforePersist() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }

    public Long getId() {
        return id;
    }

    public Wallet getFromWallet() {
        return fromWallet;
    }

    public Wallet getToWallet() {
        return toWallet;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public void setAmount(BigDecimal amount) {
        this.amount = amount == null ? null : amount.setScale(2);
    }

    public TransactionType getType() {
        return type;
    }

    public void setType(TransactionType type) {
        this.type = type;
    }

    public TransactionStatus getStatus() {
        return status;
    }

    public void setStatus(TransactionStatus status) {
        this.status = status;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public User getInitiatingUser() {
        return initiatingUser;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
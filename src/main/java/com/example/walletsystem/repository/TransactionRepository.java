package com.example.walletsystem.repository;

import com.example.walletsystem.entity.Transaction;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface TransactionRepository extends JpaRepository<Transaction, Long> {

    @Query(value = """
            select t from Transaction t
            where t.fromWallet.id = :walletId or t.toWallet.id = :walletId
            order by t.createdAt desc
            """,
            countQuery = """
            select count(t) from Transaction t
            where t.fromWallet.id = :walletId or t.toWallet.id = :walletId
            """)
    Page<Transaction> findWalletHistory(@Param("walletId") Long walletId,
                                        Pageable pageable);

    @Query("select t from Transaction t order by t.createdAt desc")
    Page<Transaction> findAllForAdmin(Pageable pageable);

    Optional<Transaction> findByIdempotencyKeyAndInitiatingUser_Id(
            String idempotencyKey,
            Long initiatingUserId);

    Optional<Transaction> findByIdempotencyKey(String idempotencyKey);
}
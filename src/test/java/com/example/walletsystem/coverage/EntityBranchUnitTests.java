package com.example.walletsystem.coverage;

import com.example.walletsystem.dto.admin.AdminTransactionResponse;
import com.example.walletsystem.entity.Transaction;
import com.example.walletsystem.entity.User;
import com.example.walletsystem.entity.Wallet;
import com.example.walletsystem.enums.Role;
import com.example.walletsystem.enums.TransactionStatus;
import com.example.walletsystem.enums.TransactionType;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class EntityBranchUnitTests {

    @Test
    void walletHandlesNullAndScaledBalancesAndUserLink() {
        User user = new User("entity@example.com", "hash", Role.USER);
        Wallet wallet = new Wallet(user);
        assertThat(wallet.getBalance()).isEqualByComparingTo("0.00");

        wallet.setBalance(null);
        assertThat(wallet.getBalance()).isNull();
        wallet.setBalance(new BigDecimal("12.34"));
        assertThat(wallet.getBalance()).isEqualByComparingTo("12.34");
        wallet.setUser(user);
        assertThat(wallet.getUser()).isSameAs(user);
    }

    @Test
    void transactionHandlesNullAmountsSettersAndAdminProjectionWithoutWallets() {
        User user = new User("initiator@example.com", "hash", Role.USER);
        Transaction transaction = new Transaction(null, null, null,
                TransactionType.ADD, TransactionStatus.SUCCESS, "entity-key", user);
        assertThat(transaction.getAmount()).isNull();
        assertThat(transaction.getFromWallet()).isNull();
        assertThat(transaction.getToWallet()).isNull();

        transaction.setAmount(null);
        assertThat(transaction.getAmount()).isNull();
        transaction.setAmount(new BigDecimal("7.89"));
        assertThat(transaction.getAmount()).isEqualByComparingTo("7.89");
        transaction.setStatus(TransactionStatus.FAILED);
        transaction.setType(TransactionType.TRANSFER);
        assertThat(transaction.getStatus()).isEqualTo(TransactionStatus.FAILED);

        AdminTransactionResponse response = AdminTransactionResponse.from(transaction);
        assertThat(response.fromWalletId()).isNull();
        assertThat(response.toWalletId()).isNull();
        assertThat(response.initiatingUserEmail()).isEqualTo("initiator@example.com");
    }

    @Test
    void transactionAndAdminProjectionHandlePresentWallets() {
        User user = new User("present@example.com", "hash", Role.USER);
        Wallet from = new Wallet(user);
        user.setWallet(from);
        Wallet to = new Wallet(user);

        java.lang.reflect.Field idField;
        try {
            idField = Wallet.class.getDeclaredField("id");
            idField.setAccessible(true);
            idField.set(from, 11L);
            idField.set(to, 22L);
        } catch (ReflectiveOperationException exception) {
            throw new RuntimeException(exception);
        }

        Transaction transaction = new Transaction(from, to, new BigDecimal("5.00"),
                TransactionType.TRANSFER, TransactionStatus.SUCCESS, "present-key", user);
        java.lang.reflect.Field txId;
        try {
            txId = Transaction.class.getDeclaredField("id");
            txId.setAccessible(true);
            txId.set(transaction, 33L);
        } catch (ReflectiveOperationException exception) {
            throw new RuntimeException(exception);
        }

        AdminTransactionResponse response = AdminTransactionResponse.from(transaction);
        assertThat(response.fromWalletId()).isEqualTo(11L);
        assertThat(response.toWalletId()).isEqualTo(22L);
        assertThat(response.id()).isEqualTo(33L);
    }
}
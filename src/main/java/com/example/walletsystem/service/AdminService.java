package com.example.walletsystem.service;

import com.example.walletsystem.dto.admin.AdminTransactionResponse;
import com.example.walletsystem.dto.admin.AdminWalletResponse;
import com.example.walletsystem.dto.wallet.PageResponse;
import com.example.walletsystem.entity.Transaction;
import com.example.walletsystem.entity.Wallet;
import com.example.walletsystem.repository.TransactionRepository;
import com.example.walletsystem.repository.WalletRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class AdminService {

    private final WalletRepository walletRepository;
    private final TransactionRepository transactionRepository;

    public AdminService(WalletRepository walletRepository,
                        TransactionRepository transactionRepository) {
        this.walletRepository = walletRepository;
        this.transactionRepository = transactionRepository;
    }

    @Transactional(readOnly = true)
    public PageResponse<AdminWalletResponse> getAllWallets(Pageable pageable) {
        Pageable descendingId = PageRequest.of(
                pageable.getPageNumber(), pageable.getPageSize(),
                Sort.by(Sort.Direction.ASC, "id"));
        Page<Wallet> wallets = walletRepository.findAll(descendingId);
        List<AdminWalletResponse> content = wallets.getContent().stream()
                .map(AdminWalletResponse::from)
                .toList();

        return new PageResponse<>(content, wallets.getNumber(), wallets.getSize(),
                wallets.getTotalElements(), wallets.getTotalPages());
    }

    @Transactional(readOnly = true)
    public PageResponse<AdminTransactionResponse> getAllTransactions(Pageable pageable) {
        Pageable descending = PageRequest.of(
                pageable.getPageNumber(), pageable.getPageSize(),
                Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<Transaction> transactions =
                transactionRepository.findAllForAdmin(descending);
        List<AdminTransactionResponse> content = transactions.getContent().stream()
                .map(AdminTransactionResponse::from)
                .toList();

        return new PageResponse<>(content, transactions.getNumber(), transactions.getSize(),
                transactions.getTotalElements(), transactions.getTotalPages());
    }
}

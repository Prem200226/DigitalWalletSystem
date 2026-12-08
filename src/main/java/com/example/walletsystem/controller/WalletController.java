package com.example.walletsystem.controller;

import com.example.walletsystem.dto.wallet.AddMoneyRequest;
import com.example.walletsystem.dto.wallet.PageResponse;
import com.example.walletsystem.dto.wallet.TransactionResponse;
import com.example.walletsystem.dto.wallet.TransferRequest;
import com.example.walletsystem.dto.wallet.WalletResponse;
import com.example.walletsystem.service.WalletService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/wallet")
public class WalletController {

    private final WalletService walletService;

    public WalletController(WalletService walletService) {
        this.walletService = walletService;
    }

    @PostMapping("/add")
    public ResponseEntity<TransactionResponse> addMoney(
            Authentication authentication,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody AddMoneyRequest request) {
        TransactionResponse response = walletService.addMoney(
                authentication.getName(), idempotencyKey, request);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/transfer")
    public ResponseEntity<TransactionResponse> transferMoney(
            Authentication authentication,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody TransferRequest request) {
        TransactionResponse response = walletService.transferMoney(
                authentication.getName(), idempotencyKey, request);
        return ResponseEntity.ok(response);
    }

    @GetMapping
    public ResponseEntity<WalletResponse> getAuthenticatedWallet(
            Authentication authentication) {
        WalletResponse response = walletService.getWallet(authentication.getName());
        return ResponseEntity.ok(response);
    }

    @GetMapping("/transactions")
    public ResponseEntity<PageResponse<TransactionResponse>> getTransactionHistory(
            Authentication authentication,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        PageResponse<TransactionResponse> response = walletService.getTransactionHistory(authentication.getName(), pageable);
        return ResponseEntity.ok(response);
    }
}
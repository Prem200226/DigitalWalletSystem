package com.example.walletsystem.controller;

import com.example.walletsystem.dto.admin.AdminTransactionResponse;
import com.example.walletsystem.dto.admin.AdminWalletResponse;
import com.example.walletsystem.dto.wallet.PageResponse;
import com.example.walletsystem.service.AdminService;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/admin")
public class AdminController {

    private final AdminService adminService;

    public AdminController(AdminService adminService) {
        this.adminService = adminService;
    }

    @GetMapping("/wallets")
    public ResponseEntity<PageResponse<AdminWalletResponse>> getWallets(
            @PageableDefault(size = 20, sort = "id", direction = Sort.Direction.ASC)
            Pageable pageable) {
        return ResponseEntity.ok(adminService.getAllWallets(pageable));
    }

    @GetMapping("/transactions")
    public ResponseEntity<PageResponse<AdminTransactionResponse>> getTransactions(
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC)
            Pageable pageable) {
        return ResponseEntity.ok(adminService.getAllTransactions(pageable));
    }
}

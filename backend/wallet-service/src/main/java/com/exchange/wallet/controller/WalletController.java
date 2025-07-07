package com.exchange.wallet.controller;

import com.exchange.common.dto.ApiResponse;
import com.exchange.wallet.dto.WithdrawRequest;
import com.exchange.wallet.entity.Withdrawal;
import com.exchange.wallet.service.WalletService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/wallet")
@RequiredArgsConstructor
public class WalletController {

    private final WalletService walletService;

    @GetMapping("/balances")
    public ResponseEntity<ApiResponse<List<?>>> getBalances(
            @RequestHeader("X-User-Id") Long userId) {
        return ResponseEntity.ok(ApiResponse.success(walletService.getBalances(userId)));
    }

    @GetMapping("/deposit/address/{currency}")
    public ResponseEntity<ApiResponse<Map<String, String>>> getDepositAddress(
            @RequestHeader("X-User-Id") Long userId,
            @PathVariable String currency) {
        String address = walletService.getDepositAddress(userId, currency);
        return ResponseEntity.ok(ApiResponse.success(Map.of(
                "currency", currency,
                "address", address
        )));
    }

    @PostMapping("/withdraw")
    public ResponseEntity<ApiResponse<Map<String, String>>> withdraw(
            @RequestHeader("X-User-Id") Long userId,
            @Valid @RequestBody WithdrawRequest request) {
        String requestId = walletService.submitWithdrawal(userId, request);
        return ResponseEntity.ok(ApiResponse.success(Map.of(
                "requestId", requestId,
                "status", "PENDING"
        )));
    }

    @GetMapping("/transactions")
    public ResponseEntity<ApiResponse<Page<Withdrawal>>> getTransactions(
            @RequestHeader("X-User-Id") Long userId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(ApiResponse.success(walletService.getWithdrawalHistory(userId, page, size)));
    }
}

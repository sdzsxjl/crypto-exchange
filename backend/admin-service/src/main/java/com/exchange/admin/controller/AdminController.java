package com.exchange.admin.controller;

import com.exchange.common.dto.ApiResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin/v1")
public class AdminController {

    @GetMapping("/users")
    public ResponseEntity<ApiResponse<List<?>>> getUsers(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        // Admin: list all users
        return ResponseEntity.ok(ApiResponse.success(List.of()));
    }

    @PostMapping("/users/{userId}/freeze")
    public ResponseEntity<ApiResponse<Void>> freezeUser(@PathVariable Long userId) {
        // Admin: freeze user account
        return ResponseEntity.ok(ApiResponse.success());
    }

    @PostMapping("/users/{userId}/unfreeze")
    public ResponseEntity<ApiResponse<Void>> unfreezeUser(@PathVariable Long userId) {
        // Admin: unfreeze user account
        return ResponseEntity.ok(ApiResponse.success());
    }

    @GetMapping("/withdrawals/pending")
    public ResponseEntity<ApiResponse<List<?>>> getPendingWithdrawals() {
        // Admin: list pending withdrawals for approval
        return ResponseEntity.ok(ApiResponse.success(List.of()));
    }

    @PostMapping("/withdrawals/{id}/approve")
    public ResponseEntity<ApiResponse<Void>> approveWithdrawal(
            @PathVariable Long id,
            @RequestHeader("X-Admin-Id") Long adminId) {
        // Admin: approve withdrawal
        return ResponseEntity.ok(ApiResponse.success());
    }

    @PostMapping("/withdrawals/{id}/reject")
    public ResponseEntity<ApiResponse<Void>> rejectWithdrawal(
            @PathVariable Long id,
            @RequestHeader("X-Admin-Id") Long adminId,
            @RequestBody Map<String, String> body) {
        // Admin: reject withdrawal with reason
        return ResponseEntity.ok(ApiResponse.success());
    }

    @GetMapping("/trading-pairs")
    public ResponseEntity<ApiResponse<List<?>>> getTradingPairs() {
        // Admin: list all trading pairs
        return ResponseEntity.ok(ApiResponse.success(List.of()));
    }

    @PostMapping("/trading-pairs")
    public ResponseEntity<ApiResponse<Void>> addTradingPair(@RequestBody Map<String, Object> body) {
        // Admin: add new trading pair
        return ResponseEntity.ok(ApiResponse.success());
    }

    @GetMapping("/risk/events")
    public ResponseEntity<ApiResponse<List<?>>> getRiskEvents() {
        // Admin: risk event dashboard
        return ResponseEntity.ok(ApiResponse.success(List.of()));
    }

    @GetMapping("/audit-logs")
    public ResponseEntity<ApiResponse<List<?>>> getAuditLogs(
            @RequestParam(defaultValue = "0") int page) {
        // Admin: audit log
        return ResponseEntity.ok(ApiResponse.success(List.of()));
    }

    @GetMapping("/system/health")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getSystemHealth() {
        // Admin: system health metrics
        return ResponseEntity.ok(ApiResponse.success(Map.of(
                "status", "UP",
                "uptime", "7d 12h",
                "users", 0,
                "orders24h", 0,
                "trades24h", 0
        )));
    }
}

package com.exchange.spot.controller;

import com.exchange.common.dto.ApiResponse;
import com.exchange.spot.dto.PlaceOrderRequest;
import com.exchange.spot.entity.SpotOrder;
import com.exchange.spot.service.OrderService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/spot")
@RequiredArgsConstructor
public class OrderController {

    private final OrderService orderService;

    @PostMapping("/order")
    public ResponseEntity<ApiResponse<SpotOrder>> placeOrder(
            @RequestHeader("X-User-Id") Long userId,
            @Valid @RequestBody PlaceOrderRequest request) {
        SpotOrder order = orderService.placeOrder(userId, request);
        return ResponseEntity.ok(ApiResponse.success(order));
    }

    @DeleteMapping("/order/{orderId}")
    public ResponseEntity<ApiResponse<SpotOrder>> cancelOrder(
            @RequestHeader("X-User-Id") Long userId,
            @PathVariable String orderId) {
        SpotOrder order = orderService.cancelOrder(userId, orderId);
        return ResponseEntity.ok(ApiResponse.success(order));
    }

    @GetMapping("/orders")
    public ResponseEntity<ApiResponse<List<SpotOrder>>> getOrders(
            @RequestHeader("X-User-Id") Long userId,
            @RequestParam String symbol,
            @RequestParam(required = false) String status) {
        List<SpotOrder> orders;
        if ("open".equals(status)) {
            orders = orderService.getOpenOrders(userId, symbol);
        } else {
            orders = orderService.getOrderHistory(userId, symbol);
        }
        return ResponseEntity.ok(ApiResponse.success(orders));
    }
}

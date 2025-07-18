package com.exchange.contract.controller;

import com.exchange.common.dto.ApiResponse;
import com.exchange.contract.dto.PlaceContractOrderRequest;
import com.exchange.contract.dto.PositionDto;
import com.exchange.contract.entity.ContractOrder;
import com.exchange.contract.entity.ContractPosition;
import com.exchange.contract.service.ContractTradingService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/contract")
@RequiredArgsConstructor
public class ContractTradingController {

    private final ContractTradingService tradingService;

    @PostMapping("/order")
    public ResponseEntity<ApiResponse<ContractOrder>> placeOrder(
            @RequestHeader("X-User-Id") Long userId,
            @Valid @RequestBody PlaceContractOrderRequest request) {
        return ResponseEntity.ok(ApiResponse.success(tradingService.placeOrder(userId, request)));
    }

    @GetMapping("/positions")
    public ResponseEntity<ApiResponse<List<PositionDto>>> getPositions(
            @RequestHeader("X-User-Id") Long userId) {
        List<ContractPosition> positions = tradingService.getOpenPositions(userId);
        List<PositionDto> dtos = positions.stream()
                .map(this::toDto)
                .collect(Collectors.toList());
        return ResponseEntity.ok(ApiResponse.success(dtos));
    }

    @GetMapping("/positions/history")
    public ResponseEntity<ApiResponse<List<PositionDto>>> getPositionHistory(
            @RequestHeader("X-User-Id") Long userId) {
        List<ContractPosition> positions = tradingService.getPositionHistory(userId);
        List<PositionDto> dtos = positions.stream()
                .map(this::toDto)
                .collect(Collectors.toList());
        return ResponseEntity.ok(ApiResponse.success(dtos));
    }

    @PostMapping("/position/{positionId}/adjust-leverage")
    public ResponseEntity<ApiResponse<PositionDto>> adjustLeverage(
            @RequestHeader("X-User-Id") Long userId,
            @PathVariable Long positionId,
            @RequestBody Map<String, Integer> body) {
        ContractPosition position = tradingService.adjustLeverage(userId, positionId, body.get("leverage"));
        return ResponseEntity.ok(ApiResponse.success(toDto(position)));
    }

    private PositionDto toDto(ContractPosition p) {
        return PositionDto.builder()
                .id(p.getId())
                .symbol(p.getContract().getSymbol())
                .side(p.getSide().name())
                .leverage(p.getLeverage())
                .entryPrice(p.getEntryPrice() != null ? p.getEntryPrice().toPlainString() : "0")
                .markPrice(p.getMarkPrice() != null ? p.getMarkPrice().toPlainString() : "0")
                .qty(p.getQty() != null ? p.getQty().toPlainString() : "0")
                .margin(p.getMargin() != null ? p.getMargin().toPlainString() : "0")
                .marginType(p.getMarginType().name())
                .unrealizedPnl(p.getUnrealizedPnl() != null ? p.getUnrealizedPnl().toPlainString() : "0")
                .pnlPercent(p.getMargin() != null && p.getMargin().compareTo(java.math.BigDecimal.ZERO) != 0
                        ? p.getUnrealizedPnl().multiply(java.math.BigDecimal.valueOf(100)).divide(p.getMargin(), 2, java.math.RoundingMode.HALF_DOWN).toPlainString() + "%"
                        : "0%")
                .liquidationPrice(p.getLiquidationPrice() != null ? p.getLiquidationPrice().toPlainString() : "0")
                .status(p.getStatus().name())
                .build();
    }
}

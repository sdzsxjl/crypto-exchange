package com.exchange.market.controller;

import com.exchange.common.dto.ApiResponse;
import com.exchange.market.service.MarketDataService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/market")
@RequiredArgsConstructor
public class MarketDataController {

    private final MarketDataService marketDataService;

    @GetMapping("/pairs")
    public ResponseEntity<ApiResponse<List<?>>> getPairs() {
        // Return trading pair list (from database in production)
        return ResponseEntity.ok(ApiResponse.success(List.of()));
    }

    @GetMapping("/ticker/{symbol}")
    public ResponseEntity<ApiResponse<?>> getTicker(@PathVariable String symbol) {
        return ResponseEntity.ok(ApiResponse.success(marketDataService.getTicker(symbol)));
    }

    @GetMapping("/klines")
    public ResponseEntity<ApiResponse<List<?>>> getKlines(
            @RequestParam String symbol,
            @RequestParam(defaultValue = "1h") String interval,
            @RequestParam(defaultValue = "500") int limit) {
        return ResponseEntity.ok(ApiResponse.success(marketDataService.getKlines(symbol, interval, limit)));
    }

    @GetMapping("/depth/{symbol}")
    public ResponseEntity<ApiResponse<?>> getDepth(
            @PathVariable String symbol,
            @RequestParam(defaultValue = "100") int limit) {
        // Return order book depth from matching engine
        return ResponseEntity.ok(ApiResponse.success(null));
    }
}

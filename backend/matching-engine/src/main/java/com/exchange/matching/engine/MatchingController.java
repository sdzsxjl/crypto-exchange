package com.exchange.matching.engine;

import com.exchange.matching.model.Order;
import com.exchange.matching.model.Trade;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * REST API for the matching engine.
 * Called by spot-trading service to place/cancel orders.
 */
@RestController
@RequestMapping("/internal/matching")
@RequiredArgsConstructor
public class MatchingController {

    private final MatchingEngine matchingEngine;

    /**
     * Place an order into the matching engine.
     */
    @PostMapping("/order")
    public ResponseEntity<MatchResult> placeOrder(@RequestBody OrderRequest request) {
        Order order = Order.builder()
                .orderId(request.orderId())
                .userId(request.userId())
                .pairId(request.pairId())
                .symbol(request.symbol())
                .side(request.side())
                .type(request.type())
                .price(request.price())
                .stopPrice(request.stopPrice())
                .originalQty(request.quantity())
                .remainingQty(request.quantity())
                .executedQty(BigDecimal.ZERO)
                .executedQuote(BigDecimal.ZERO)
                .status(Order.OrderStatus.NEW)
                .timeInForce(request.timeInForce() != null ? request.timeInForce() : Order.TimeInForce.GTC)
                .createdAt(java.time.Instant.now())
                .build();

        List<Trade> trades = matchingEngine.placeOrder(order);

        return ResponseEntity.ok(new MatchResult(
                order.getOrderId(),
                order.getStatus().name(),
                order.getExecutedQty(),
                order.getExecutedQuote(),
                order.getRemainingQty(),
                trades
        ));
    }

    /**
     * Cancel an order.
     */
    @DeleteMapping("/order")
    public ResponseEntity<?> cancelOrder(@RequestParam String symbol, @RequestParam String orderId) {
        return matchingEngine.cancelOrder(symbol, orderId)
                .map(o -> ResponseEntity.ok(Map.of(
                        "orderId", o.getOrderId(),
                        "status", "CANCELED")))
                .orElse(ResponseEntity.notFound().build());
    }

    /**
     * Get best bid/ask for a symbol.
     */
    @GetMapping("/best-price")
    public ResponseEntity<Map<String, Object>> getBestPrice(@RequestParam String symbol) {
        BigDecimal bid = matchingEngine.getBestBid(symbol);
        BigDecimal ask = matchingEngine.getBestAsk(symbol);
        return ResponseEntity.ok(Map.of(
                "symbol", symbol,
                "bestBid", bid != null ? bid.toPlainString() : "0",
                "bestAsk", ask != null ? ask.toPlainString() : "0"
        ));
    }

    /**
     * Initialize a trading pair's order book.
     */
    @PostMapping("/init-pair")
    public ResponseEntity<String> initPair(@RequestBody Map<String, Object> body) {
        long pairId = ((Number) body.get("pairId")).longValue();
        String symbol = (String) body.get("symbol");
        int pricePrecision = body.containsKey("pricePrecision")
                ? ((Number) body.get("pricePrecision")).intValue() : 2;
        int qtyPrecision = body.containsKey("qtyPrecision")
                ? ((Number) body.get("qtyPrecision")).intValue() : 5;

        matchingEngine.initOrderBook(pairId, symbol, pricePrecision, qtyPrecision);
        return ResponseEntity.ok("Order book initialized: " + symbol);
    }

    // --- Inner types ---

    public record OrderRequest(
            String orderId, Long userId, long pairId, String symbol,
            Order.OrderSide side, Order.OrderType type,
            BigDecimal price, BigDecimal stopPrice, BigDecimal quantity,
            Order.TimeInForce timeInForce) {}

    public record MatchResult(
            String orderId, String status,
            BigDecimal executedQty, BigDecimal executedQuote,
            BigDecimal remainingQty, List<Trade> trades) {}
}

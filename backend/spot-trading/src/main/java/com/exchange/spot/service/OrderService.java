package com.exchange.spot.service;

import com.exchange.common.enums.*;
import com.exchange.common.exception.BusinessException;
import com.exchange.common.exception.ErrorCode;
import com.exchange.common.util.DecimalUtils;
import com.exchange.spot.client.MatchingEngineClient;
import com.exchange.spot.dto.PlaceOrderRequest;
import com.exchange.spot.entity.SpotOrder;
import com.exchange.spot.entity.TradingPair;
import com.exchange.spot.repository.SpotOrderRepository;
import com.exchange.spot.repository.TradingPairRepository;
import com.exchange.spot.settlement.TradeSettlementService;
import com.exchange.spot.settlement.WalletBalanceManager;
import jakarta.annotation.PostConstruct;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Complete order service with full trading lifecycle:
 *   验证 → 冻结余额 → 发送撮合引擎 → 成交结算 → 解冻剩余
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrderService {

    private final SpotOrderRepository orderRepository;
    private final TradingPairRepository pairRepository;
    private final MatchingEngineClient matchingClient;
    private final TradeSettlementService settlementService;
    private final WalletBalanceManager balanceManager;

    /**
     * Initialize all active trading pairs in the matching engine on startup.
     */
    @PostConstruct
    public void initTradingPairs() {
        List<TradingPair> pairs = pairRepository.findAll();
        for (TradingPair pair : pairs) {
            if (pair.getStatus() == TradingPairStatus.ACTIVE) {
                matchingClient.initPair(pair.getId(), pair.getSymbol(),
                        pair.getPricePrecision(), pair.getQtyPrecision());
            }
        }
        log.info("Initialized {} trading pairs in matching engine", pairs.size());
    }

    /**
     * Complete order placement flow:
     *   1. Validate pair & parameters
     *   2. Freeze required balance
     *   3. Save order record
     *   4. Send to matching engine
     *   5. Settle executed trades
     *   6. Handle remaining quantity (GTC stays in book, IOC/FOK cancelled)
     */
    @Transactional
    public SpotOrder placeOrder(Long userId, PlaceOrderRequest request) {
        // 1. Validate trading pair
        TradingPair pair = pairRepository.findBySymbol(request.getSymbol())
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "Trading pair not found"));

        if (pair.getStatus() != TradingPairStatus.ACTIVE) {
            throw new BusinessException(ErrorCode.TRADING_PAIR_SUSPENDED);
        }

        // 2. Validate parameters
        validateOrderParams(request, pair);

        // 3. Freeze balance
        freezeOrderBalance(userId, request, pair);

        // 4. Create and save order
        SpotOrder order = new SpotOrder();
        order.setOrderId("o_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16));
        order.setUserId(userId);
        order.setPair(pair);
        order.setSide(request.getSide());
        order.setOrderType(request.getType());
        order.setPrice(request.getPrice());
        order.setOriginalQty(request.getQuantity());
        order.setExecutedQty(BigDecimal.ZERO);
        order.setExecutedQuote(BigDecimal.ZERO);
        order.setStatus(OrderStatus.NEW);
        order.setTimeInForce(request.getTimeInForce());
        orderRepository.save(order);

        log.info("Order placed: {} {} {} {} @ {} type={}",
                order.getOrderId(), request.getSide(), request.getQuantity(),
                pair.getSymbol(), request.getPrice(), request.getType());

        // 5. Send to matching engine
        MatchingEngineClient.MatchResult result = matchingClient.placeOrder(
                new MatchingEngineClient.OrderRequest(
                        order.getOrderId(), userId, pair.getId(), pair.getSymbol(),
                        request.getSide(), request.getType(), request.getPrice(),
                        null, request.getQuantity(), request.getTimeInForce()));

        // 6. Settle executed trades
        settlementService.settleTrades(order, pair, result);

        log.info("Order executed: {} status={} filled={}/{} trades={}",
                order.getOrderId(), result.status(), result.executedQty(),
                request.getQuantity(), result.trades().size());

        return order;
    }

    @Transactional
    public SpotOrder cancelOrder(Long userId, String orderId) {
        SpotOrder order = orderRepository.findByOrderId(orderId)
                .orElseThrow(() -> new BusinessException(ErrorCode.ORDER_NOT_FOUND));

        if (!order.getUserId().equals(userId)) {
            throw new BusinessException(ErrorCode.INSUFFICIENT_PERMISSIONS);
        }

        if (order.getStatus() == OrderStatus.FILLED
                || order.getStatus() == OrderStatus.CANCELED) {
            throw new BusinessException(20022, "Order cannot be canceled");
        }

        // Cancel in matching engine
        matchingClient.cancelOrder(order.getPair().getSymbol(), orderId);

        // Unfreeze remaining balance
        settlementService.unfreezeAfterCancel(order, order.getPair());

        log.info("Order canceled: {}", orderId);
        return order;
    }

    public List<SpotOrder> getOpenOrders(Long userId, String symbol) {
        TradingPair pair = pairRepository.findBySymbol(symbol)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "Trading pair not found"));

        return orderRepository.findByUserIdAndPairIdAndStatusIn(
                userId, pair.getId(), List.of(OrderStatus.NEW, OrderStatus.PARTIALLY_FILLED));
    }

    public List<SpotOrder> getOrderHistory(Long userId, String symbol) {
        TradingPair pair = pairRepository.findBySymbol(symbol)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "Trading pair not found"));

        return orderRepository.findByUserIdAndPairIdOrderByCreatedAtDesc(userId, pair.getId());
    }

    /**
     * Freeze the required balance before sending order to matching engine.
     * BUY: freeze quote currency (e.g., USDT)
     * SELL: freeze base currency (e.g., BTC)
     */
    private void freezeOrderBalance(Long userId, PlaceOrderRequest request, TradingPair pair) {
        if (request.getSide() == OrderSide.BUY) {
            BigDecimal requiredQuote = request.getType() == OrderType.LIMIT
                    ? request.getPrice().multiply(request.getQuantity())
                    : BigDecimal.valueOf(999999999); // Market buy: freeze a large amount
            balanceManager.freezeBalance(userId, pair.getQuoteCurrencyId(), requiredQuote, WalletType.SPOT);
        } else {
            balanceManager.freezeBalance(userId, pair.getBaseCurrencyId(), request.getQuantity(), WalletType.SPOT);
        }
    }

    private void validateOrderParams(PlaceOrderRequest request, TradingPair pair) {
        if (DecimalUtils.lessThan(request.getQuantity(), pair.getMinOrderQty())) {
            throw new BusinessException(ErrorCode.ORDER_QTY_TOO_SMALL);
        }

        if (request.getType() == OrderType.LIMIT) {
            if (request.getPrice() == null || DecimalUtils.lessOrEqual(request.getPrice(), BigDecimal.ZERO)) {
                throw new BusinessException(ErrorCode.PRICE_OUT_OF_RANGE);
            }
        }
    }
}

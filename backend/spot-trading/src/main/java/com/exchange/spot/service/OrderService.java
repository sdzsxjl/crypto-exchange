package com.exchange.spot.service;

import com.exchange.common.enums.OrderSide;
import com.exchange.common.enums.OrderStatus;
import com.exchange.common.enums.OrderType;
import com.exchange.common.enums.TimeInForce;
import com.exchange.common.exception.BusinessException;
import com.exchange.common.exception.ErrorCode;
import com.exchange.common.util.DecimalUtils;
import com.exchange.spot.dto.PlaceOrderRequest;
import com.exchange.spot.entity.SpotOrder;
import com.exchange.spot.entity.TradingPair;
import com.exchange.spot.repository.SpotOrderRepository;
import com.exchange.spot.repository.TradingPairRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrderService {

    private final SpotOrderRepository orderRepository;
    private final TradingPairRepository pairRepository;

    /**
     * Place a new order.
     * Validates input, freezes balance, and sends to matching engine.
     */
    @Transactional
    public SpotOrder placeOrder(Long userId, PlaceOrderRequest request) {
        // 1. Validate trading pair
        TradingPair pair = pairRepository.findBySymbol(request.getSymbol())
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "Trading pair not found"));

        if (pair.getStatus() != com.exchange.common.enums.TradingPairStatus.ACTIVE) {
            throw new BusinessException(ErrorCode.TRADING_PAIR_SUSPENDED);
        }

        // 2. Validate parameters
        validateOrderParams(request, pair);

        // 3. Calculate fees and notional
        BigDecimal notional = request.getType() == OrderType.LIMIT
                ? request.getPrice().multiply(request.getQuantity())
                : BigDecimal.ZERO; // For market orders, we can't know exact notional

        if (request.getType() == OrderType.LIMIT
                && DecimalUtils.lessThan(notional, pair.getMinOrderNotional())) {
            throw new BusinessException(20021, "Order value below minimum notional");
        }

        // 4. Create order record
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

        order = orderRepository.save(order);

        log.info("Order placed: {} {} {} {} @ {} (type={})",
                order.getOrderId(), request.getSide(), request.getQuantity(),
                pair.getSymbol(), request.getPrice(), request.getType());

        // 5. TODO: Freeze balance via wallet-service
        // 6. TODO: Send to matching engine via gRPC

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

        order.setStatus(OrderStatus.CANCELED);
        orderRepository.save(order);

        // TODO: Send cancel to matching engine and unfreeze balance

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

    private void validateOrderParams(PlaceOrderRequest request, TradingPair pair) {
        // Check min order qty
        if (DecimalUtils.lessThan(request.getQuantity(), pair.getMinOrderQty())) {
            throw new BusinessException(ErrorCode.ORDER_QTY_TOO_SMALL);
        }

        // Validate price for limit orders
        if (request.getType() == OrderType.LIMIT) {
            if (request.getPrice() == null || DecimalUtils.lessOrEqual(request.getPrice(), BigDecimal.ZERO)) {
                throw new BusinessException(ErrorCode.PRICE_OUT_OF_RANGE);
            }
        }
    }
}

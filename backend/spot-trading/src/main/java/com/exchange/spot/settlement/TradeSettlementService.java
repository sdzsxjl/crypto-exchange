package com.exchange.spot.settlement;

import com.exchange.common.enums.OrderStatus;
import com.exchange.common.enums.WalletType;
import com.exchange.common.exception.BusinessException;
import com.exchange.common.exception.ErrorCode;
import com.exchange.spot.client.MatchingEngineClient;
import com.exchange.spot.entity.SpotOrder;
import com.exchange.spot.entity.TradingPair;
import com.exchange.spot.repository.SpotOrderRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * Handles post-trade settlement: updates order status, calculates fees,
 * and updates wallet balances for both maker and taker.
 *
 * In production, wallet balance updates would call wallet-service API.
 * Here we use a simplified in-process approach via WalletBalanceManager.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TradeSettlementService {

    private final SpotOrderRepository orderRepository;
    private final WalletBalanceManager balanceManager;

    /**
     * Settle trades after matching engine execution.
     */
    @Transactional
    public void settleTrades(SpotOrder takerOrder, TradingPair pair,
                              MatchingEngineClient.MatchResult matchResult) {

        if (matchResult.trades().isEmpty()) {
            // No trades executed
            if ("REJECTED".equals(matchResult.status())) {
                // Unfreeze taker's balance
                handleRejectedOrder(takerOrder, pair);
            }
            return;
        }

        // Update taker order
        takerOrder.setExecutedQty(matchResult.executedQty());
        takerOrder.setExecutedQuote(matchResult.executedQuote());

        if (takerOrder.getExecutedQty().compareTo(BigDecimal.ZERO) > 0) {
            takerOrder.setAvgFillPrice(
                    matchResult.executedQuote().divide(matchResult.executedQty(), 10, RoundingMode.HALF_DOWN));
        }

        if (matchResult.remainingQty().compareTo(BigDecimal.ZERO) == 0) {
            takerOrder.setStatus(OrderStatus.FILLED);
        } else if (matchResult.executedQty().compareTo(BigDecimal.ZERO) > 0) {
            takerOrder.setStatus(OrderStatus.PARTIALLY_FILLED);
        }

        orderRepository.save(takerOrder);

        // Settle each trade
        for (MatchingEngineClient.TradeInfo trade : matchResult.trades()) {
            settleSingleTrade(trade, pair);
        }
    }

    /**
     * Settle a single trade: transfer assets between maker and taker.
     *
     * BUY order: pay quote (USDT) → receive base (BTC)
     * SELL order: pay base (BTC) → receive quote (USDT)
     */
    private void settleSingleTrade(MatchingEngineClient.TradeInfo trade, TradingPair pair) {
        BigDecimal tradeValue = trade.quoteAmount(); // price * qty in quote currency
        BigDecimal tradeQty = trade.qty();

        // Calculate fees
        BigDecimal makerFeeRate = pair.getMakerFeeRate(); // e.g. 0.001 = 0.1%
        BigDecimal takerFeeRate = pair.getTakerFeeRate();

        BigDecimal makerFee = tradeQty.multiply(makerFeeRate).setScale(8, RoundingMode.HALF_DOWN);
        BigDecimal takerFee = tradeQty.multiply(takerFeeRate).setScale(8, RoundingMode.HALF_DOWN);

        if (trade.buyerMaker()) {
            // Maker is the BUYER
            Long makerId = trade.makerUserId();
            Long takerId = trade.takerUserId();

            // Maker (buyer): pays quote, receives base (minus fee)
            BigDecimal baseReceived = tradeQty.subtract(makerFee);
            balanceManager.debitBalance(makerId, pair.getQuoteCurrencyId(), tradeValue, WalletType.SPOT);
            balanceManager.creditBalance(makerId, pair.getBaseCurrencyId(), baseReceived, WalletType.SPOT);

            // Taker (seller): pays base, receives quote (minus fee)
            BigDecimal quoteReceived = tradeValue.subtract(
                    takerFee.multiply(trade.price()));
            balanceManager.debitBalance(takerId, pair.getBaseCurrencyId(), tradeQty, WalletType.SPOT);
            balanceManager.creditBalance(takerId, pair.getQuoteCurrencyId(), quoteReceived, WalletType.SPOT);

            log.debug("Trade settled: {} maker=buyer qty={} price={} makerFee={} takerFee={}",
                    trade.tradeId(), tradeQty, trade.price(), makerFee, takerFee);

        } else {
            // Maker is the SELLER, Taker is the BUYER
            Long makerId = trade.makerUserId();
            Long takerId = trade.takerUserId();

            // Maker (seller): pays base, receives quote (minus fee)
            BigDecimal quoteReceived = tradeValue.subtract(
                    makerFee.multiply(trade.price()));
            balanceManager.debitBalance(makerId, pair.getBaseCurrencyId(), tradeQty, WalletType.SPOT);
            balanceManager.creditBalance(makerId, pair.getQuoteCurrencyId(), quoteReceived, WalletType.SPOT);

            // Taker (buyer): pays quote, receives base (minus fee)
            BigDecimal baseReceived = tradeQty.subtract(takerFee);
            balanceManager.debitBalance(takerId, pair.getQuoteCurrencyId(), tradeValue, WalletType.SPOT);
            balanceManager.creditBalance(takerId, pair.getBaseCurrencyId(), baseReceived, WalletType.SPOT);

            log.debug("Trade settled: {} taker=buyer qty={} price={} makerFee={} takerFee={}",
                    trade.tradeId(), tradeQty, trade.price(), makerFee, takerFee);
        }
    }

    /**
     * Handle rejected order: unfreeze balance.
     */
    private void handleRejectedOrder(SpotOrder order, TradingPair pair) {
        order.setStatus(OrderStatus.REJECTED);
        orderRepository.save(order);

        // Unfreeze the locked balance
        BigDecimal totalAmount = order.getPrice() != null
                ? order.getPrice().multiply(order.getOriginalQty())
                : BigDecimal.ZERO;

        if (order.getSide() == com.exchange.common.enums.OrderSide.BUY) {
            balanceManager.unfreezeBalance(order.getUserId(), pair.getQuoteCurrencyId(), totalAmount, WalletType.SPOT);
        } else {
            balanceManager.unfreezeBalance(order.getUserId(), pair.getBaseCurrencyId(), order.getOriginalQty(), WalletType.SPOT);
        }
    }

    /**
     * Unfreeze remaining balance for partially-filled GTC orders.
     */
    @Transactional
    public void unfreezeAfterCancel(SpotOrder order, TradingPair pair) {
        order.setStatus(OrderStatus.CANCELED);
        orderRepository.save(order);

        if (order.getExecutedQty().compareTo(order.getOriginalQty()) < 0) {
            BigDecimal unfilledQty = order.getOriginalQty().subtract(order.getExecutedQty());

            if (order.getSide() == com.exchange.common.enums.OrderSide.BUY) {
                BigDecimal unfilledValue = order.getPrice().multiply(unfilledQty);
                balanceManager.unfreezeBalance(order.getUserId(), pair.getQuoteCurrencyId(), unfilledValue, WalletType.SPOT);
            } else {
                balanceManager.unfreezeBalance(order.getUserId(), pair.getBaseCurrencyId(), unfilledQty, WalletType.SPOT);
            }
        }
    }
}

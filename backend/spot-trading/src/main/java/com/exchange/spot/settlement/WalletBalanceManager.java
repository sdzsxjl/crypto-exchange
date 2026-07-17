package com.exchange.spot.settlement;

import com.exchange.common.enums.WalletType;
import com.exchange.common.exception.BusinessException;
import com.exchange.common.exception.ErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Simplified in-memory wallet balance manager for spot trading settlement.
 *
 * In production, this would call the wallet-service API to update actual wallet
 * balances in the database with optimistic locking.
 *
 * For now, this provides a local balance tracking so the trading flow works end-to-end.
 */
@Slf4j
@Component
public class WalletBalanceManager {

    // userId -> currencyId -> balance
    private final ConcurrentHashMap<Long, ConcurrentHashMap<Long, BigDecimal>> balances = new ConcurrentHashMap<>();
    // userId -> currencyId -> frozen balance
    private final ConcurrentHashMap<Long, ConcurrentHashMap<Long, BigDecimal>> frozen = new ConcurrentHashMap<>();

    /**
     * Credit (add) balance.
     */
    public void creditBalance(Long userId, Long currencyId, BigDecimal amount, WalletType walletType) {
        if (amount.compareTo(BigDecimal.ZERO) <= 0) return;

        balances.computeIfAbsent(userId, k -> new ConcurrentHashMap<>())
                .merge(currencyId, amount, BigDecimal::add);

        log.debug("Balance credited: userId={}, currencyId={}, amount={}", userId, currencyId, amount);
    }

    /**
     * Debit (subtract) from available balance.
     */
    public void debitBalance(Long userId, Long currencyId, BigDecimal amount, WalletType walletType) {
        if (amount.compareTo(BigDecimal.ZERO) <= 0) return;

        BigDecimal current = getBalance(userId, currencyId);
        BigDecimal currentFrozen = getFrozen(userId, currencyId);
        BigDecimal available = current.subtract(currentFrozen);

        if (available.compareTo(amount) < 0) {
            throw new BusinessException(ErrorCode.INSUFFICIENT_BALANCE,
                    String.format("User %d has %s, needs %s", userId, available, amount));
        }

        balances.get(userId).put(currencyId, current.subtract(amount));
        log.debug("Balance debited: userId={}, currencyId={}, amount={}", userId, currencyId, amount);
    }

    /**
     * Freeze balance (reserve for open orders).
     */
    public void freezeBalance(Long userId, Long currencyId, BigDecimal amount, WalletType walletType) {
        if (amount.compareTo(BigDecimal.ZERO) <= 0) return;

        BigDecimal current = getBalance(userId, currencyId);
        BigDecimal currentFrozen = getFrozen(userId, currencyId);
        BigDecimal available = current.subtract(currentFrozen);

        if (available.compareTo(amount) < 0) {
            throw new BusinessException(ErrorCode.INSUFFICIENT_BALANCE,
                    "Cannot freeze: insufficient available balance");
        }

        frozen.computeIfAbsent(userId, k -> new ConcurrentHashMap<>())
                .merge(currencyId, amount, BigDecimal::add);
        log.debug("Balance frozen: userId={}, currencyId={}, amount={}", userId, currencyId, amount);
    }

    /**
     * Unfreeze balance.
     */
    public void unfreezeBalance(Long userId, Long currencyId, BigDecimal amount, WalletType walletType) {
        if (amount.compareTo(BigDecimal.ZERO) <= 0) return;

        BigDecimal currentFrozen = getFrozen(userId, currencyId);
        if (currentFrozen.compareTo(amount) < 0) {
            log.warn("Unfreeze amount exceeds frozen: userId={}, currencyId={}, frozen={}, amount={}",
                    userId, currencyId, currentFrozen, amount);
        }

        BigDecimal actualUnfreeze = currentFrozen.min(amount);
        frozen.get(userId).put(currencyId, currentFrozen.subtract(actualUnfreeze));
        log.debug("Balance unfrozen: userId={}, currencyId={}, amount={}", userId, currencyId, actualUnfreeze);
    }

    /**
     * Get total balance for a user and currency.
     */
    public BigDecimal getBalance(Long userId, Long currencyId) {
        return balances.getOrDefault(userId, new ConcurrentHashMap<>())
                .getOrDefault(currencyId, BigDecimal.ZERO);
    }

    /**
     * Get frozen balance.
     */
    public BigDecimal getFrozen(Long userId, Long currencyId) {
        return frozen.getOrDefault(userId, new ConcurrentHashMap<>())
                .getOrDefault(currencyId, BigDecimal.ZERO);
    }

    /**
     * Get available (unfrozen) balance.
     */
    public BigDecimal getAvailable(Long userId, Long currencyId) {
        return getBalance(userId, currencyId).subtract(getFrozen(userId, currencyId));
    }

    /**
     * For testing: set an initial balance.
     */
    public void setBalance(Long userId, Long currencyId, BigDecimal amount) {
        balances.computeIfAbsent(userId, k -> new ConcurrentHashMap<>())
                .put(currencyId, amount);
    }
}

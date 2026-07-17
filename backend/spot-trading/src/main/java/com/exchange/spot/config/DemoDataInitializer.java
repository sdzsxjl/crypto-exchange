package com.exchange.spot.config;

import com.exchange.spot.settlement.WalletBalanceManager;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/**
 * Seeds demo data so the exchange can be tested immediately without
 * setting up real wallets or performing deposits.
 *
 * In production, this would be removed — users fund accounts via blockchain deposits.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DemoDataInitializer {

    private final WalletBalanceManager balanceManager;

    @PostConstruct
    public void seedDemoBalances() {
        // Trading pair: BTCUSDT (baseCurrencyId=1=BTC, quoteCurrencyId=3=USDT)
        long BTC = 1;
        long USDT = 3;
        long ETH = 2;

        // Demo user 1 (userId=1001): 100,000 USDT + 10 BTC + 100 ETH
        balanceManager.setBalance(1001L, USDT, new BigDecimal("100000"));
        balanceManager.setBalance(1001L, BTC, new BigDecimal("10"));
        balanceManager.setBalance(1001L, ETH, new BigDecimal("100"));

        // Demo user 2 (userId=1002): 100,000 USDT + 10 BTC + 100 ETH
        balanceManager.setBalance(1002L, USDT, new BigDecimal("100000"));
        balanceManager.setBalance(1002L, BTC, new BigDecimal("10"));
        balanceManager.setBalance(1002L, ETH, new BigDecimal("100"));

        log.info("Demo balances seeded: user1=100k USDT/10 BTC, user2=100k USDT/10 BTC");
    }
}

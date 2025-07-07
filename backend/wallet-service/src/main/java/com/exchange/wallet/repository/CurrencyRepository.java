package com.exchange.wallet.repository;

import com.exchange.wallet.entity.Currency;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface CurrencyRepository extends JpaRepository<Currency, Long> {

    Optional<Currency> findBySymbol(String symbol);

    Optional<Currency> findBySymbolAndChain(String symbol, String chain);
}

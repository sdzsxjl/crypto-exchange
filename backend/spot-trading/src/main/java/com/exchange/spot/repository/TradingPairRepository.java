package com.exchange.spot.repository;

import com.exchange.spot.entity.TradingPair;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface TradingPairRepository extends JpaRepository<TradingPair, Long> {

    Optional<TradingPair> findBySymbol(String symbol);

    List<TradingPair> findByStatus(String status);
}

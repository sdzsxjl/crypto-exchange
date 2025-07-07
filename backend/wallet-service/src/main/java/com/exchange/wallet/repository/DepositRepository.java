package com.exchange.wallet.repository;

import com.exchange.wallet.entity.Deposit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface DepositRepository extends JpaRepository<Deposit, Long> {

    Optional<Deposit> findByTxHash(String txHash);

    boolean existsByTxHash(String txHash);
}

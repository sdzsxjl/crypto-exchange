package com.exchange.wallet.repository;

import com.exchange.wallet.entity.DepositAddress;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface DepositAddressRepository extends JpaRepository<DepositAddress, Long> {

    Optional<DepositAddress> findByUserIdAndCurrencyId(Long userId, Long currencyId);

    Optional<DepositAddress> findByAddress(String address);

    List<DepositAddress> findByCurrencyId(Long currencyId);
}

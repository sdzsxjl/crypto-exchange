package com.exchange.wallet.repository;

import com.exchange.common.enums.WalletType;
import com.exchange.wallet.entity.Wallet;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;

@Repository
public interface WalletRepository extends JpaRepository<Wallet, Long> {

    List<Wallet> findByUserId(Long userId);

    Optional<Wallet> findByUserIdAndCurrencyIdAndWalletType(Long userId, Long currencyId, WalletType walletType);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT w FROM Wallet w WHERE w.userId = :userId AND w.currency.id = :currencyId AND w.walletType = :walletType")
    Optional<Wallet> findByUserIdAndCurrencyIdAndWalletTypeForUpdate(Long userId, Long currencyId, WalletType walletType);

    List<Wallet> findByUserIdAndWalletType(Long userId, WalletType walletType);
}

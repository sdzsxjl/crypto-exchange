package com.exchange.wallet.repository;

import com.exchange.wallet.entity.Withdrawal;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface WithdrawalRepository extends JpaRepository<Withdrawal, Long> {

    Optional<Withdrawal> findByRequestId(String requestId);

    Page<Withdrawal> findByUserIdOrderByCreatedAtDesc(Long userId, Pageable pageable);
}

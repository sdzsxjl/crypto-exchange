package com.exchange.spot.repository;

import com.exchange.common.enums.OrderStatus;
import com.exchange.spot.entity.SpotOrder;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface SpotOrderRepository extends JpaRepository<SpotOrder, Long> {

    Optional<SpotOrder> findByOrderId(String orderId);

    List<SpotOrder> findByUserIdAndPairIdAndStatusIn(Long userId, Long pairId, List<OrderStatus> statuses);

    List<SpotOrder> findByUserIdAndPairIdOrderByCreatedAtDesc(Long userId, Long pairId);
}

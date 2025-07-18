package com.exchange.contract.repository;

import com.exchange.contract.entity.ContractOrder;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ContractOrderRepository extends JpaRepository<ContractOrder, Long> {

    Optional<ContractOrder> findByOrderId(String orderId);

    List<ContractOrder> findByUserIdAndContractIdOrderByCreatedAtDesc(Long userId, Long contractId);
}

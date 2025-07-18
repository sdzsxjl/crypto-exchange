package com.exchange.contract.repository;

import com.exchange.contract.entity.ContractPosition;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ContractPositionRepository extends JpaRepository<ContractPosition, Long> {

    List<ContractPosition> findByUserIdAndStatus(Long userId, ContractPosition.PositionStatus status);

    List<ContractPosition> findByStatus(ContractPosition.PositionStatus status);

    Optional<ContractPosition> findByUserIdAndContractIdAndStatus(
            Long userId, Long contractId, ContractPosition.PositionStatus status);

    List<ContractPosition> findByUserIdOrderByCreatedAtDesc(Long userId);
}

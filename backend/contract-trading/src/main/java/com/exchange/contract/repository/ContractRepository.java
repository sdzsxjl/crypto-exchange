package com.exchange.contract.repository;

import com.exchange.contract.entity.Contract;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ContractRepository extends JpaRepository<Contract, Long> {

    Optional<Contract> findBySymbol(String symbol);

    List<Contract> findByStatus(Contract.ContractStatus status);
}

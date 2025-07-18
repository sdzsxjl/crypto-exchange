package com.exchange.contract.service;

import com.exchange.common.enums.OrderSide;
import com.exchange.common.enums.OrderStatus;
import com.exchange.common.enums.OrderType;
import com.exchange.common.enums.TimeInForce;
import com.exchange.common.exception.BusinessException;
import com.exchange.common.exception.ErrorCode;
import com.exchange.contract.dto.PlaceContractOrderRequest;
import com.exchange.contract.entity.Contract;
import com.exchange.contract.entity.ContractOrder;
import com.exchange.contract.entity.ContractPosition;
import com.exchange.contract.repository.ContractOrderRepository;
import com.exchange.contract.repository.ContractPositionRepository;
import com.exchange.contract.repository.ContractRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class ContractTradingService {

    private final ContractRepository contractRepository;
    private final ContractPositionRepository positionRepository;
    private final ContractOrderRepository orderRepository;
    private final LiquidationEngine liquidationEngine;

    /**
     * Open a new position or increase existing position.
     */
    @Transactional
    public ContractOrder placeOrder(Long userId, PlaceContractOrderRequest request) {
        // 1. Validate contract
        Contract contract = contractRepository.findBySymbol(request.getSymbol())
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "Contract not found"));

        if (contract.getStatus() != Contract.ContractStatus.ACTIVE) {
            throw new BusinessException(20031, "Contract is not active");
        }

        // 2. Validate leverage
        if (request.getLeverage() < 1 || request.getLeverage() > contract.getMaxLeverage()) {
            throw new BusinessException(20032, "Leverage must be between 1x and " + contract.getMaxLeverage() + "x");
        }

        // 3. Validate quantity
        if (request.getQty().compareTo(contract.getLotSize()) < 0) {
            throw new BusinessException(20033, "Quantity below lot size");
        }

        // 4. Calculate required margin for new positions
        BigDecimal markPrice = getMarkPrice(contract.getSymbol());
        BigDecimal requiredMargin = liquidationEngine.calculateInitialMargin(
                request.getQty(), request.getPrice() != null ? request.getPrice() : markPrice,
                request.getLeverage());

        // 5. For limit orders, validate price
        if (request.getType() == OrderType.LIMIT && request.getPrice() != null) {
            if (request.getPrice().compareTo(BigDecimal.ZERO) <= 0) {
                throw new BusinessException(ErrorCode.PRICE_OUT_OF_RANGE);
            }
        }

        // 6. Check existing position
        ContractPosition existingPosition = positionRepository
                .findByUserIdAndContractIdAndStatus(userId, contract.getId(), ContractPosition.PositionStatus.OPEN)
                .orElse(null);

        // 7. Create order
        ContractOrder order = new ContractOrder();
        order.setOrderId("co_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16));
        order.setUserId(userId);
        order.setContract(contract);
        order.setSide(request.getSide());
        boolean isReduce = request.isReduceOnly();
        order.setPositionEffect(isReduce
                ? ContractOrder.PositionEffect.CLOSE : ContractOrder.PositionEffect.OPEN);
        order.setOrderType(request.getType());
        order.setPrice(request.getPrice());
        order.setQty(request.getQty());
        order.setLeverage(request.getLeverage());
        order.setReduceOnly(isReduce);
        order.setTimeInForce(request.getTimeInForce() != null ? request.getTimeInForce() : TimeInForce.GTC);
        order.setStatus(OrderStatus.NEW);
        orderRepository.save(order);

        // 8. TODO: Send to matching engine via Kafka
        log.info("Contract order placed: {} {} {} {}x qty={} price={}",
                order.getOrderId(), request.getSide(), contract.getSymbol(),
                request.getLeverage(), request.getQty(), request.getPrice());

        return order;
    }

    /**
     * Get all open positions for a user.
     */
    public List<ContractPosition> getOpenPositions(Long userId) {
        return positionRepository.findByUserIdAndStatus(userId, ContractPosition.PositionStatus.OPEN);
    }

    /**
     * Get position history.
     */
    public List<ContractPosition> getPositionHistory(Long userId) {
        return positionRepository.findByUserIdOrderByCreatedAtDesc(userId);
    }

    /**
     * Adjust leverage for a position.
     */
    @Transactional
    public ContractPosition adjustLeverage(Long userId, Long positionId, int newLeverage) {
        ContractPosition position = positionRepository.findById(positionId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "Position not found"));

        if (!position.getUserId().equals(userId)) {
            throw new BusinessException(ErrorCode.INSUFFICIENT_PERMISSIONS);
        }

        if (position.getStatus() != ContractPosition.PositionStatus.OPEN) {
            throw new BusinessException(20034, "Position is not open");
        }

        int maxLeverage = position.getContract().getMaxLeverage();
        if (newLeverage < 1 || newLeverage > maxLeverage) {
            throw new BusinessException(20032, "Leverage must be between 1x and " + maxLeverage + "x");
        }

        position.setLeverage(newLeverage);
        // Recalculate liquidation price
        position.setLiquidationPrice(position.calculateLiquidationPrice());
        positionRepository.save(position);

        log.info("Leverage adjusted: position={}, newLeverage={}x, newLiqPrice={}",
                positionId, newLeverage, position.getLiquidationPrice());

        return position;
    }

    /**
     * Check all open positions for liquidation risk.
     */
    @Transactional
    public void runLiquidationCheck() {
        List<ContractPosition> openPositions = positionRepository.findByStatus(ContractPosition.PositionStatus.OPEN);

        for (ContractPosition position : openPositions) {
            BigDecimal markPrice = getMarkPrice(position.getContract().getSymbol());
            LiquidationEngine.LiquidationResult result = liquidationEngine.checkPosition(position, markPrice);

            if (result.shouldLiquidate()) {
                position.setStatus(ContractPosition.PositionStatus.LIQUIDATING);
                positionRepository.save(position);
                log.warn("Position {} liquidated! User={}, contract={}",
                        position.getId(), position.getUserId(),
                        position.getContract().getSymbol());
                // TODO: Publish liquidation event to Kafka
            }
        }
    }

    /**
     * Get current mark price for a contract.
     * In production, this comes from the market data service.
     */
    private BigDecimal getMarkPrice(String symbol) {
        // Mock mark price — in production fetch from market-data service
        return switch (symbol) {
            case "BTCUSDT_PERP" -> new BigDecimal("43250");
            case "ETHUSDT_PERP" -> new BigDecimal("2300");
            default -> new BigDecimal("100");
        };
    }
}

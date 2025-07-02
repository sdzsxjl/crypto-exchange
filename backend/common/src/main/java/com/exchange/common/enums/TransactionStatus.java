package com.exchange.common.enums;

public enum TransactionStatus {
    PENDING,
    CONFIRMING,
    CREDITED,
    ORPHANED,

    // Withdrawal-specific
    APPROVED,
    PROCESSING,
    BROADCAST,
    COMPLETED,
    REJECTED,
    FAILED
}

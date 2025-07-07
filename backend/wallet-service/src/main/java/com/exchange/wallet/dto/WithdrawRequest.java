package com.exchange.wallet.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class WithdrawRequest {

    @NotBlank(message = "Currency is required")
    private String currency;

    @NotBlank(message = "Address is required")
    private String address;

    @Positive(message = "Amount must be positive")
    private BigDecimal amount;

    private String network;
    private String memo;
    private String twoFactorCode;
}

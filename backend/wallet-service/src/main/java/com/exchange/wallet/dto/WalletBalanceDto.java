package com.exchange.wallet.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WalletBalanceDto {
    private String currency;
    private Long currencyId;
    private String walletType;
    private String balance;
    private String frozenBalance;
    private String availableBalance;
}

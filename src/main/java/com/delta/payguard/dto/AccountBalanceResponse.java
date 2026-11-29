package com.delta.payguard.dto;

import com.delta.payguard.model.AccountType;
import java.math.BigDecimal;

public record AccountBalanceResponse(
        String accountNumber,
        String name,
        AccountType accountType,
        BigDecimal balance,
        String currency
) {
}

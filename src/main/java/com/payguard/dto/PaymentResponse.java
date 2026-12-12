package com.payguard.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record PaymentResponse(
        String paymentId,
        String orderReference,
        BigDecimal amount,
        String currency,
        String status,
        String transactionId,
        LocalDateTime processedAt,
        boolean idempotentReplay
) {
    public PaymentResponse withReplayFlag(boolean isReplay) {
        return new PaymentResponse(
                this.paymentId,
                this.orderReference,
                this.amount,
                this.currency,
                this.status,
                this.transactionId,
                this.processedAt,
                isReplay
        );
    }
}

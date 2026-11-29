package com.delta.payguard.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

public record PaymentRequest(
        @NotBlank(message = "Booking reference cannot be blank")
        String bookingReference,

        @NotBlank(message = "Customer ID cannot be blank")
        String customerId,

        @NotNull(message = "Amount is required")
        @DecimalMin(value = "0.50", message = "Minimum transaction amount is 0.50")
        BigDecimal amount,

        @NotBlank(message = "Currency cannot be blank")
        String currency,

        @NotBlank(message = "Payment method token cannot be blank")
        String paymentMethodToken
) {
}

package com.payguard.service;

import com.payguard.dto.PaymentRequest;

public interface PaymentGateway {

    GatewayChargeResult charge(String idempotencyKey, PaymentRequest request);

    record GatewayChargeResult(String paymentId, String status) {
    }
}

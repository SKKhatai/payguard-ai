package com.payguard.service;

import com.payguard.dto.PaymentRequest;
import com.payguard.exception.PaymentGatewayException;
import com.stripe.exception.StripeException;
import com.stripe.model.PaymentIntent;
import com.stripe.net.RequestOptions;
import com.stripe.param.PaymentIntentCreateParams;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class StripePaymentGateway implements PaymentGateway {

    private final String apiKey;

    public StripePaymentGateway(@Value("${stripe.api-key:}") String apiKey) {
        this.apiKey = apiKey;
    }

    @Override
    public GatewayChargeResult charge(String idempotencyKey, PaymentRequest request) {
        if (apiKey == null || apiKey.isBlank()) {
            String simulatedId = "pi_sim_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
            return new GatewayChargeResult(simulatedId, "SUCCEEDED");
        }

        try {
            long amountInCents = request.amount().multiply(BigDecimal.valueOf(100)).longValueExact();

            PaymentIntentCreateParams params = PaymentIntentCreateParams.builder()
                    .setAmount(amountInCents)
                    .setCurrency(request.currency().toLowerCase())
                    .setPaymentMethod(request.paymentMethodToken())
                    .setConfirm(true)
                    .setAutomaticPaymentMethods(
                            PaymentIntentCreateParams.AutomaticPaymentMethods.builder()
                                    .setEnabled(true)
                                    .setAllowRedirects(PaymentIntentCreateParams.AutomaticPaymentMethods.AllowRedirects.NEVER)
                                    .build()
                    )
                    .putMetadata("orderReference", request.orderReference())
                    .putMetadata("customerId", request.customerId())
                    .build();

            RequestOptions options = RequestOptions.builder()
                    .setApiKey(apiKey)
                    .setIdempotencyKey(idempotencyKey)
                    .build();

            PaymentIntent intent = PaymentIntent.create(params, options);
            return new GatewayChargeResult(intent.getId(), intent.getStatus().toUpperCase());
        } catch (StripeException e) {
            throw new PaymentGatewayException("Stripe charge failed: " + e.getMessage(), e);
        }
    }
}

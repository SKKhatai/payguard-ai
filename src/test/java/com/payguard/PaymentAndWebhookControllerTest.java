package com.payguard;

import com.payguard.repository.LedgerTransactionRepository;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class PaymentAndWebhookControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private LedgerTransactionRepository transactionRepository;

    @Value("${stripe.webhook-secret}")
    private String webhookSecret;

    @Test
    void paymentEndpointsValidateHeadersReplayAndTampering() throws Exception {
        String body = """
                {
                  "orderReference": "ORD-MVC-100",
                  "customerId": "CUST-501",
                  "amount": 320.00,
                  "currency": "USD",
                  "paymentMethodToken": "pm_card_visa"
                }
                """;

        mockMvc.perform(post("/api/v1/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/payments")
                        .header("Idempotency-Key", "mvc-key-100")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("SUCCEEDED"))
                .andExpect(jsonPath("$.idempotentReplay").value(false));

        mockMvc.perform(post("/api/v1/payments")
                        .header("Idempotency-Key", "mvc-key-100")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.idempotentReplay").value(true));

        String tamperedBody = """
                {
                  "orderReference": "ORD-MVC-100",
                  "customerId": "CUST-501",
                  "amount": 1.00,
                  "currency": "USD",
                  "paymentMethodToken": "pm_card_visa"
                }
                """;

        mockMvc.perform(post("/api/v1/payments")
                        .header("Idempotency-Key", "mvc-key-100")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(tamperedBody))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void stripeWebhookVerifiesHmacSignatureAndDeduplicatesEvents() throws Exception {
        String succeededPayload = """
                {
                  "id": "evt_test_succeeded_001",
                  "object": "event",
                  "type": "payment_intent.succeeded",
                  "data": {
                    "object": {
                      "id": "pi_webhook_001",
                      "object": "payment_intent",
                      "amount": 15000,
                      "currency": "usd",
                      "metadata": {
                        "orderReference": "ORD-WH-001"
                      }
                    }
                  }
                }
                """;

        mockMvc.perform(post("/api/v1/webhooks/stripe")
                        .header("Stripe-Signature", "t=12345,v1=invalidsignature")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(succeededPayload))
                .andExpect(status().isBadRequest());

        String validSig = signStripePayload(succeededPayload, webhookSecret);

        mockMvc.perform(post("/api/v1/webhooks/stripe")
                        .header("Stripe-Signature", validSig)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(succeededPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SETTLED"));

        Assertions.assertEquals(1, transactionRepository.findByReferenceId("ORD-WH-001").size());

        mockMvc.perform(post("/api/v1/webhooks/stripe")
                        .header("Stripe-Signature", validSig)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(succeededPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ALREADY_PROCESSED"));

        Assertions.assertEquals(1, transactionRepository.findByReferenceId("ORD-WH-001").size());

        String refundPayload = """
                {
                  "id": "evt_test_refund_001",
                  "object": "event",
                  "type": "charge.refunded",
                  "data": {
                    "object": {
                      "id": "ch_webhook_001",
                      "object": "charge",
                      "amount": 15000,
                      "amount_refunded": 15000,
                      "metadata": {
                        "orderReference": "ORD-WH-001"
                      }
                    }
                  }
                }
                """;

        mockMvc.perform(post("/api/v1/webhooks/stripe")
                        .header("Stripe-Signature", signStripePayload(refundPayload, webhookSecret))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(refundPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REFUND_RECORDED"));

        Assertions.assertEquals(2, transactionRepository.findByReferenceId("ORD-WH-001").size());
    }

    private String signStripePayload(String payload, String secret) throws Exception {
        long timestamp = Instant.now().getEpochSecond();
        String signedPayload = timestamp + "." + payload;
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] digest = mac.doFinal(signedPayload.getBytes(StandardCharsets.UTF_8));
        return "t=" + timestamp + ",v1=" + HexFormat.of().formatHex(digest);
    }
}

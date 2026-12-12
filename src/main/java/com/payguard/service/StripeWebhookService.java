package com.payguard.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.payguard.dto.WebhookResponse;
import com.payguard.exception.InvalidWebhookSignatureException;
import com.payguard.model.EntryType;
import com.payguard.model.IdempotencyRecord;
import com.payguard.model.IdempotencyStatus;
import com.payguard.repository.IdempotencyRecordRepository;
import com.payguard.repository.LedgerTransactionRepository;
import com.stripe.exception.SignatureVerificationException;
import com.stripe.model.Event;
import com.stripe.net.Webhook;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StripeWebhookService {

    private static final String WEBHOOK_KEY_PREFIX = "webhook:";

    private final String webhookSecret;
    private final DoubleEntryLedgerService ledgerService;
    private final LedgerTransactionRepository transactionRepository;
    private final IdempotencyRecordRepository idempotencyRepository;
    private final ObjectMapper objectMapper;

    public StripeWebhookService(@Value("${stripe.webhook-secret}") String webhookSecret,
                                DoubleEntryLedgerService ledgerService,
                                LedgerTransactionRepository transactionRepository,
                                IdempotencyRecordRepository idempotencyRepository,
                                ObjectMapper objectMapper) {
        this.webhookSecret = webhookSecret;
        this.ledgerService = ledgerService;
        this.transactionRepository = transactionRepository;
        this.idempotencyRepository = idempotencyRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public WebhookResponse handleWebhook(String rawPayload, String signatureHeader) {
        if (signatureHeader == null || signatureHeader.isBlank()) {
            throw new InvalidWebhookSignatureException("Missing Stripe-Signature header");
        }

        Event event;
        try {
            event = Webhook.constructEvent(rawPayload, signatureHeader, webhookSecret);
        } catch (SignatureVerificationException ex) {
            throw new InvalidWebhookSignatureException("Invalid Stripe webhook signature", ex);
        }

        String dedupKey = WEBHOOK_KEY_PREFIX + event.getId();
        if (idempotencyRepository.existsById(dedupKey)) {
            return new WebhookResponse(event.getId(), event.getType(), "ALREADY_PROCESSED");
        }

        JsonNode dataObject = parseDataObject(rawPayload);
        String outcome = switch (event.getType()) {
            case "payment_intent.succeeded" -> handlePaymentSucceeded(dataObject);
            case "charge.refunded" -> handleChargeRefunded(dataObject);
            default -> "IGNORED";
        };

        IdempotencyRecord record = new IdempotencyRecord(dedupKey, event.getType(), IdempotencyStatus.COMPLETED);
        record.setStatusCode(200);
        idempotencyRepository.save(record);

        return new WebhookResponse(event.getId(), event.getType(), outcome);
    }

    private String handlePaymentSucceeded(JsonNode dataObject) {
        String objectId = dataObject.path("id").asText();
        String orderRef = dataObject.path("metadata").path("orderReference").asText(objectId);
        BigDecimal amount = BigDecimal.valueOf(dataObject.path("amount").asLong(0), 2);

        if (amount.compareTo(BigDecimal.ZERO) <= 0 || transactionRepository.existsByReferenceId(orderRef)) {
            return "SKIPPED";
        }

        ledgerService.postTransaction(
                orderRef,
                "Webhook settlement for order " + orderRef + " (Gateway: " + objectId + ")",
                List.of(
                        new DoubleEntryLedgerService.EntryItem(PaymentProcessingService.ACC_CUSTOMER_RECEIVABLE, EntryType.DEBIT, amount),
                        new DoubleEntryLedgerService.EntryItem(PaymentProcessingService.ACC_MERCHANT_REVENUE, EntryType.CREDIT, amount)
                )
        );
        return "SETTLED";
    }

    private String handleChargeRefunded(JsonNode dataObject) {
        String objectId = dataObject.path("id").asText();
        String orderRef = dataObject.path("metadata").path("orderReference").asText(objectId);
        long refundedCents = dataObject.path("amount_refunded").asLong(0);
        if (refundedCents <= 0) {
            refundedCents = dataObject.path("amount").asLong(0);
        }
        BigDecimal refundAmount = BigDecimal.valueOf(refundedCents, 2);

        if (refundAmount.compareTo(BigDecimal.ZERO) <= 0) {
            return "SKIPPED";
        }

        ledgerService.postTransaction(
                orderRef,
                "Webhook refund reversal for order " + orderRef + " (Charge: " + objectId + ")",
                List.of(
                        new DoubleEntryLedgerService.EntryItem(PaymentProcessingService.ACC_MERCHANT_REVENUE, EntryType.DEBIT, refundAmount),
                        new DoubleEntryLedgerService.EntryItem(PaymentProcessingService.ACC_CUSTOMER_RECEIVABLE, EntryType.CREDIT, refundAmount)
                )
        );
        return "REFUND_RECORDED";
    }

    private JsonNode parseDataObject(String rawPayload) {
        try {
            return objectMapper.readTree(rawPayload).path("data").path("object");
        } catch (Exception ex) {
            throw new IllegalArgumentException("Malformed webhook JSON payload", ex);
        }
    }
}

package com.payguard.service;

import com.payguard.dto.PaymentRequest;
import com.payguard.dto.PaymentResponse;
import com.payguard.model.EntryType;
import com.payguard.model.LedgerTransaction;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;

@Service
public class PaymentProcessingService {

    public static final String ACC_CUSTOMER_RECEIVABLE = "CUSTOMER_RECEIVABLE";
    public static final String ACC_MERCHANT_REVENUE = "MERCHANT_REVENUE";
    public static final String ACC_REFUND_PAYABLE = "REFUND_PAYABLE";

    private final IdempotencyService idempotencyService;
    private final DoubleEntryLedgerService ledgerService;
    private final PaymentGateway paymentGateway;

    public PaymentProcessingService(IdempotencyService idempotencyService,
                                    DoubleEntryLedgerService ledgerService,
                                    PaymentGateway paymentGateway) {
        this.idempotencyService = idempotencyService;
        this.ledgerService = ledgerService;
        this.paymentGateway = paymentGateway;
    }

    public PaymentResponse processPayment(String idempotencyKey, PaymentRequest request) {
        String requestHash = idempotencyService.computePayloadHash(request);

        Optional<PaymentResponse> cached = idempotencyService.checkOrLock(idempotencyKey, requestHash);
        if (cached.isPresent()) {
            return cached.get();
        }

        try {
            PaymentGateway.GatewayChargeResult charge = paymentGateway.charge(idempotencyKey, request);

            List<DoubleEntryLedgerService.EntryItem> ledgerEntries = List.of(
                    new DoubleEntryLedgerService.EntryItem(ACC_CUSTOMER_RECEIVABLE, EntryType.DEBIT, request.amount()),
                    new DoubleEntryLedgerService.EntryItem(ACC_MERCHANT_REVENUE, EntryType.CREDIT, request.amount())
            );

            LedgerTransaction tx = ledgerService.postTransaction(
                    request.orderReference(),
                    "Payment for order " + request.orderReference() + " (Gateway: " + charge.paymentId() + ")",
                    ledgerEntries
            );

            PaymentResponse response = new PaymentResponse(
                    charge.paymentId(),
                    request.orderReference(),
                    request.amount(),
                    request.currency(),
                    charge.status(),
                    tx.getId().toString(),
                    LocalDateTime.now(),
                    false
            );

            idempotencyService.markCompleted(idempotencyKey, response, 201);
            return response;
        } catch (Exception ex) {
            idempotencyService.markFailed(idempotencyKey);
            throw ex;
        }
    }
}

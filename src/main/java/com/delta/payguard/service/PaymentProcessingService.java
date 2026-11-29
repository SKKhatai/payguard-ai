package com.delta.payguard.service;

import com.delta.payguard.dto.PaymentRequest;
import com.delta.payguard.dto.PaymentResponse;
import com.delta.payguard.model.EntryType;
import com.delta.payguard.model.LedgerTransaction;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class PaymentProcessingService {

    public static final String ACC_CUSTOMER_RECEIVABLE = "CUSTOMER_RECEIVABLE";
    public static final String ACC_DELTA_TICKET_REVENUE = "DELTA_TICKET_REVENUE";

    private final IdempotencyService idempotencyService;
    private final DoubleEntryLedgerService ledgerService;

    public PaymentProcessingService(IdempotencyService idempotencyService,
                                    DoubleEntryLedgerService ledgerService) {
        this.idempotencyService = idempotencyService;
        this.ledgerService = ledgerService;
    }

    public PaymentResponse processPayment(String idempotencyKey, PaymentRequest request) {
        // 1. Calculate payload hash for tampering detection
        String requestHash = idempotencyService.computePayloadHash(request);

        // 2. Check cache or acquire in-progress lock
        Optional<PaymentResponse> cached = idempotencyService.checkOrLock(idempotencyKey, requestHash);
        if (cached.isPresent()) {
            return cached.get();
        }

        try {
            // 3. Process mock / Stripe test mode payment
            String paymentId = "pi_delta_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);

            // 4. Post double-entry balancing ledger rows
            List<DoubleEntryLedgerService.EntryItem> ledgerEntries = List.of(
                    new DoubleEntryLedgerService.EntryItem(ACC_CUSTOMER_RECEIVABLE, EntryType.DEBIT, request.amount()),
                    new DoubleEntryLedgerService.EntryItem(ACC_DELTA_TICKET_REVENUE, EntryType.CREDIT, request.amount())
            );

            LedgerTransaction tx = ledgerService.postTransaction(
                    request.bookingReference(),
                    "Flight ticket payment for booking " + request.bookingReference() + " (Stripe: " + paymentId + ")",
                    ledgerEntries
            );

            // 5. Build successful response
            PaymentResponse response = new PaymentResponse(
                    paymentId,
                    request.bookingReference(),
                    request.amount(),
                    request.currency(),
                    "SUCCEEDED",
                    tx.getId().toString(),
                    LocalDateTime.now(),
                    false
            );

            // 6. Cache response and mark idempotency key as COMPLETED
            idempotencyService.markCompleted(idempotencyKey, response, 200);

            return response;
        } catch (Exception ex) {
            // If processing failed, release the lock so the customer can retry later
            idempotencyService.markFailed(idempotencyKey);
            throw ex;
        }
    }
}

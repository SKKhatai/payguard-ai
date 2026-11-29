package com.delta.payguard;

import com.delta.payguard.dto.PaymentRequest;
import com.delta.payguard.dto.PaymentResponse;
import com.delta.payguard.service.DoubleEntryLedgerService;
import com.delta.payguard.service.PaymentProcessingService;
import java.math.BigDecimal;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class PayguardAiApplicationTests {

    @Autowired
    private PaymentProcessingService paymentProcessingService;

    @Autowired
    private DoubleEntryLedgerService ledgerService;

    @Test
    void testIdempotentPaymentExecution() {
        String key = "test-idem-key-001";
        PaymentRequest request = new PaymentRequest(
                "BOOK-9021",
                "CUST-4412",
                new BigDecimal("250.00"),
                "USD",
                "tok_visa_test"
        );

        // First attempt: should execute and succeed
        PaymentResponse response1 = paymentProcessingService.processPayment(key, request);
        Assertions.assertNotNull(response1);
        Assertions.assertEquals("SUCCEEDED", response1.status());
        Assertions.assertFalse(response1.idempotentReplay());

        // Second attempt with exact same key: should return cached result with idempotentReplay = true
        PaymentResponse response2 = paymentProcessingService.processPayment(key, request);
        Assertions.assertNotNull(response2);
        Assertions.assertEquals(response1.paymentId(), response2.paymentId());
        Assertions.assertEquals(response1.transactionId(), response2.transactionId());
        Assertions.assertTrue(response2.idempotentReplay());

        // Verify ledger balances correctly updated
        var balance = ledgerService.getAccountBalance(PaymentProcessingService.ACC_CUSTOMER_RECEIVABLE);
        Assertions.assertTrue(balance.balance().compareTo(BigDecimal.ZERO) > 0);
    }
}

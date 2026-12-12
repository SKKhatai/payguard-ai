package com.payguard;

import com.payguard.dto.PaymentRequest;
import com.payguard.dto.PaymentResponse;
import com.payguard.exception.IdempotencyPayloadMismatchException;
import com.payguard.repository.LedgerTransactionRepository;
import com.payguard.service.DoubleEntryLedgerService;
import com.payguard.service.PaymentProcessingService;
import java.math.BigDecimal;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class PayguardApplicationTests {

    @Autowired
    private PaymentProcessingService paymentProcessingService;

    @Autowired
    private DoubleEntryLedgerService ledgerService;

    @Autowired
    private LedgerTransactionRepository transactionRepository;

    @Test
    void testIdempotentPaymentExecutionAndReplay() {
        String key = "idem-test-001";
        PaymentRequest request = new PaymentRequest(
                "ORD-9021",
                "CUST-4412",
                new BigDecimal("250.00"),
                "USD",
                "pm_card_visa"
        );

        PaymentResponse response1 = paymentProcessingService.processPayment(key, request);
        Assertions.assertNotNull(response1);
        Assertions.assertEquals("SUCCEEDED", response1.status());
        Assertions.assertFalse(response1.idempotentReplay());

        PaymentResponse response2 = paymentProcessingService.processPayment(key, request);
        Assertions.assertNotNull(response2);
        Assertions.assertEquals(response1.paymentId(), response2.paymentId());
        Assertions.assertEquals(response1.transactionId(), response2.transactionId());
        Assertions.assertTrue(response2.idempotentReplay());

        Assertions.assertEquals(1, transactionRepository.findByReferenceId("ORD-9021").size());
        var balance = ledgerService.getAccountBalance(PaymentProcessingService.ACC_CUSTOMER_RECEIVABLE);
        Assertions.assertTrue(balance.balance().compareTo(BigDecimal.ZERO) > 0);
    }

    @Test
    void testPayloadTamperingThrowsMismatchException() {
        String key = "idem-tamper-002";
        PaymentRequest original = new PaymentRequest(
                "ORD-9022",
                "CUST-4412",
                new BigDecimal("100.00"),
                "USD",
                "pm_card_visa"
        );

        paymentProcessingService.processPayment(key, original);

        PaymentRequest tampered = new PaymentRequest(
                "ORD-9022",
                "CUST-4412",
                new BigDecimal("10.00"),
                "USD",
                "pm_card_visa"
        );

        Assertions.assertThrows(
                IdempotencyPayloadMismatchException.class,
                () -> paymentProcessingService.processPayment(key, tampered)
        );
    }
}

package com.payguard;

import com.payguard.dto.PaymentRequest;
import com.payguard.dto.PaymentResponse;
import com.payguard.exception.IdempotencyConflictException;
import com.payguard.repository.LedgerTransactionRepository;
import com.payguard.service.PaymentProcessingService;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class ConcurrencyIdempotencyTest {

    @Autowired
    private PaymentProcessingService paymentProcessingService;

    @Autowired
    private LedgerTransactionRepository transactionRepository;

    @Test
    void concurrentRequestsWithSameKeyChargeOnlyOnce() throws Exception {
        int threads = 10;
        String idempotencyKey = "idem-concurrent-999";
        String orderRef = "ORD-CONCURRENT-999";
        PaymentRequest request = new PaymentRequest(
                orderRef,
                "CUST-8801",
                new BigDecimal("175.00"),
                "USD",
                "pm_card_visa"
        );

        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch readyLatch = new CountDownLatch(threads);
        CountDownLatch startLatch = new CountDownLatch(1);
        List<Future<String>> futures = new ArrayList<>();

        AtomicInteger primaryExecutions = new AtomicInteger(0);
        AtomicInteger replayExecutions = new AtomicInteger(0);
        AtomicInteger conflicts = new AtomicInteger(0);

        for (int i = 0; i < threads; i++) {
            futures.add(executor.submit(() -> {
                readyLatch.countDown();
                startLatch.await();
                try {
                    PaymentResponse res = paymentProcessingService.processPayment(idempotencyKey, request);
                    if (res.idempotentReplay()) {
                        replayExecutions.incrementAndGet();
                    } else {
                        primaryExecutions.incrementAndGet();
                    }
                    return res.transactionId();
                } catch (IdempotencyConflictException ex) {
                    conflicts.incrementAndGet();
                    return "CONFLICT";
                }
            }));
        }

        readyLatch.await();
        startLatch.countDown();

        for (Future<String> future : futures) {
            future.get();
        }
        executor.shutdown();

        Assertions.assertEquals(1, primaryExecutions.get());
        Assertions.assertEquals(threads, primaryExecutions.get() + replayExecutions.get() + conflicts.get());
        Assertions.assertEquals(1, transactionRepository.findByReferenceId(orderRef).size());
    }
}

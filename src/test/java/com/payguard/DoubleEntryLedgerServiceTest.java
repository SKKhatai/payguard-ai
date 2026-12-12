package com.payguard;

import com.payguard.exception.AccountNotFoundException;
import com.payguard.exception.ImbalancedLedgerException;
import com.payguard.model.AccountType;
import com.payguard.model.EntryType;
import com.payguard.model.LedgerAccount;
import com.payguard.model.LedgerTransaction;
import com.payguard.repository.LedgerAccountRepository;
import com.payguard.repository.LedgerTransactionRepository;
import com.payguard.service.DoubleEntryLedgerService;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DoubleEntryLedgerServiceTest {

    @Mock
    private LedgerAccountRepository accountRepository;

    @Mock
    private LedgerTransactionRepository transactionRepository;

    @InjectMocks
    private DoubleEntryLedgerService ledgerService;

    @Test
    void throwsWhenDebitsDoNotEqualCredits() {
        List<DoubleEntryLedgerService.EntryItem> entries = List.of(
                new DoubleEntryLedgerService.EntryItem("CUSTOMER_RECEIVABLE", EntryType.DEBIT, new BigDecimal("100.00")),
                new DoubleEntryLedgerService.EntryItem("MERCHANT_REVENUE", EntryType.CREDIT, new BigDecimal("99.00"))
        );

        Assertions.assertThrows(
                ImbalancedLedgerException.class,
                () -> ledgerService.postTransaction("ORD-1", "Mismatch", entries)
        );
        Mockito.verifyNoInteractions(accountRepository, transactionRepository);
    }

    @Test
    void throwsWhenFewerThanTwoEntries() {
        List<DoubleEntryLedgerService.EntryItem> entries = List.of(
                new DoubleEntryLedgerService.EntryItem("CUSTOMER_RECEIVABLE", EntryType.DEBIT, new BigDecimal("50.00"))
        );

        Assertions.assertThrows(
                ImbalancedLedgerException.class,
                () -> ledgerService.postTransaction("ORD-2", "Single leg", entries)
        );
    }

    @Test
    void throwsWhenAccountMissing() {
        Mockito.when(accountRepository.findByAccountNumberForUpdate("UNKNOWN_ACC"))
                .thenReturn(Optional.empty());

        List<DoubleEntryLedgerService.EntryItem> entries = List.of(
                new DoubleEntryLedgerService.EntryItem("UNKNOWN_ACC", EntryType.DEBIT, new BigDecimal("50.00")),
                new DoubleEntryLedgerService.EntryItem("MERCHANT_REVENUE", EntryType.CREDIT, new BigDecimal("50.00"))
        );

        Assertions.assertThrows(
                AccountNotFoundException.class,
                () -> ledgerService.postTransaction("ORD-3", "Missing account", entries)
        );
    }

    @Test
    void postsBalancedTransactionSuccessfully() {
        LedgerAccount receivable = new LedgerAccount("CUSTOMER_RECEIVABLE", "Receivables", AccountType.ASSET, "USD");
        LedgerAccount revenue = new LedgerAccount("MERCHANT_REVENUE", "Revenue", AccountType.REVENUE, "USD");

        Mockito.when(accountRepository.findByAccountNumberForUpdate("CUSTOMER_RECEIVABLE"))
                .thenReturn(Optional.of(receivable));
        Mockito.when(accountRepository.findByAccountNumberForUpdate("MERCHANT_REVENUE"))
                .thenReturn(Optional.of(revenue));
        Mockito.when(transactionRepository.save(Mockito.any(LedgerTransaction.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        LedgerTransaction tx = ledgerService.postTransaction(
                "ORD-4",
                "Balanced order",
                List.of(
                        new DoubleEntryLedgerService.EntryItem("CUSTOMER_RECEIVABLE", EntryType.DEBIT, new BigDecimal("120.00")),
                        new DoubleEntryLedgerService.EntryItem("MERCHANT_REVENUE", EntryType.CREDIT, new BigDecimal("120.00"))
                )
        );

        Assertions.assertEquals(2, tx.getEntries().size());
        Assertions.assertEquals(0, new BigDecimal("120.0000").compareTo(receivable.getBalance()));
        Assertions.assertEquals(0, new BigDecimal("120.0000").compareTo(revenue.getBalance()));
    }
}

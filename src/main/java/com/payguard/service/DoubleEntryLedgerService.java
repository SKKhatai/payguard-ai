package com.payguard.service;

import com.payguard.dto.AccountBalanceResponse;
import com.payguard.dto.TransactionDetailResponse;
import com.payguard.exception.AccountNotFoundException;
import com.payguard.exception.ImbalancedLedgerException;
import com.payguard.model.EntryType;
import com.payguard.model.JournalEntry;
import com.payguard.model.LedgerAccount;
import com.payguard.model.LedgerTransaction;
import com.payguard.repository.LedgerAccountRepository;
import com.payguard.repository.LedgerTransactionRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DoubleEntryLedgerService {

    public record EntryItem(String accountNumber, EntryType entryType, BigDecimal amount) {}

    private final LedgerAccountRepository accountRepository;
    private final LedgerTransactionRepository transactionRepository;

    public DoubleEntryLedgerService(LedgerAccountRepository accountRepository,
                                    LedgerTransactionRepository transactionRepository) {
        this.accountRepository = accountRepository;
        this.transactionRepository = transactionRepository;
    }

    @Transactional
    public LedgerTransaction postTransaction(String referenceId, String description, List<EntryItem> entries) {
        if (entries == null || entries.size() < 2) {
            throw new ImbalancedLedgerException("A double-entry transaction requires at least two entry lines");
        }

        BigDecimal totalDebits = BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP);
        BigDecimal totalCredits = BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP);

        for (EntryItem item : entries) {
            BigDecimal scaledAmount = item.amount().setScale(4, RoundingMode.HALF_UP);
            if (item.entryType() == EntryType.DEBIT) {
                totalDebits = totalDebits.add(scaledAmount);
            } else {
                totalCredits = totalCredits.add(scaledAmount);
            }
        }

        if (totalDebits.compareTo(totalCredits) != 0) {
            throw new ImbalancedLedgerException(
                    String.format("Double-entry balance violation: Debits (%s) != Credits (%s)", totalDebits, totalCredits)
            );
        }

        LedgerTransaction transaction = new LedgerTransaction(referenceId, description);

        for (EntryItem item : entries) {
            LedgerAccount account = accountRepository.findByAccountNumberForUpdate(item.accountNumber())
                    .orElseThrow(() -> new AccountNotFoundException("Ledger account not found: " + item.accountNumber()));

            BigDecimal scaledAmount = item.amount().setScale(4, RoundingMode.HALF_UP);
            account.applyEntry(item.entryType(), scaledAmount);
            accountRepository.save(account);

            transaction.addEntry(new JournalEntry(account, item.entryType(), scaledAmount));
        }

        return transactionRepository.save(transaction);
    }

    @Transactional(readOnly = true)
    public AccountBalanceResponse getAccountBalance(String accountNumber) {
        LedgerAccount account = accountRepository.findByAccountNumber(accountNumber)
                .orElseThrow(() -> new AccountNotFoundException("Account not found: " + accountNumber));

        return new AccountBalanceResponse(
                account.getAccountNumber(),
                account.getName(),
                account.getAccountType(),
                account.getBalance(),
                account.getCurrency()
        );
    }

    @Transactional(readOnly = true)
    public List<TransactionDetailResponse> getTransactionsByReference(String referenceId) {
        return transactionRepository.findByReferenceId(referenceId).stream()
                .map(tx -> new TransactionDetailResponse(
                        tx.getId(),
                        tx.getReferenceId(),
                        tx.getDescription(),
                        tx.getCreatedAt(),
                        tx.getEntries().stream()
                                .map(e -> new TransactionDetailResponse.JournalEntryDto(
                                        e.getId(),
                                        e.getAccount().getAccountNumber(),
                                        e.getAccount().getName(),
                                        e.getEntryType(),
                                        e.getAmount()
                                ))
                                .toList()
                ))
                .toList();
    }
}

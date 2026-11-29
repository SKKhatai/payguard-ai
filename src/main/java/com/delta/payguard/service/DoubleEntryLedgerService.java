package com.delta.payguard.service;

import com.delta.payguard.dto.AccountBalanceResponse;
import com.delta.payguard.dto.TransactionDetailResponse;
import com.delta.payguard.exception.AccountNotFoundException;
import com.delta.payguard.exception.ImbalancedLedgerException;
import com.delta.payguard.model.EntryType;
import com.delta.payguard.model.JournalEntry;
import com.delta.payguard.model.LedgerAccount;
import com.delta.payguard.model.LedgerTransaction;
import com.delta.payguard.repository.LedgerAccountRepository;
import com.delta.payguard.repository.LedgerTransactionRepository;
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

        // 1. Invariant Check: Sum of Debits MUST equal Sum of Credits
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

        // 2. Create the Transaction record
        LedgerTransaction transaction = new LedgerTransaction(referenceId, description);

        // 3. Process each journal entry under row-level lock
        for (EntryItem item : entries) {
            LedgerAccount account = accountRepository.findByAccountNumberForUpdate(item.accountNumber())
                    .orElseThrow(() -> new AccountNotFoundException("Ledger account not found: " + item.accountNumber()));

            BigDecimal scaledAmount = item.amount().setScale(4, RoundingMode.HALF_UP);
            account.applyEntry(item.entryType(), scaledAmount);
            accountRepository.save(account);

            JournalEntry entry = new JournalEntry(account, item.entryType(), scaledAmount);
            transaction.addEntry(entry);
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
        List<LedgerTransaction> txs = transactionRepository.findByReferenceId(referenceId);
        return txs.stream().map(tx -> new TransactionDetailResponse(
                tx.getId(),
                tx.getReferenceId(),
                tx.getDescription(),
                tx.getCreatedAt(),
                tx.getEntries().stream().map(e -> new TransactionDetailResponse.JournalEntryDto(
                        e.getId(),
                        e.getAccount().getAccountNumber(),
                        e.getAccount().getName(),
                        e.getEntryType(),
                        e.getAmount()
                )).toList()
        )).toList();
    }
}

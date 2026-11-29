package com.delta.payguard.controller;

import com.delta.payguard.dto.AccountBalanceResponse;
import com.delta.payguard.dto.TransactionDetailResponse;
import com.delta.payguard.service.DoubleEntryLedgerService;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/ledger")
public class LedgerController {

    private final DoubleEntryLedgerService ledgerService;

    public LedgerController(DoubleEntryLedgerService ledgerService) {
        this.ledgerService = ledgerService;
    }

    @GetMapping("/accounts/{accountNumber}/balance")
    public ResponseEntity<AccountBalanceResponse> getAccountBalance(@PathVariable String accountNumber) {
        AccountBalanceResponse balance = ledgerService.getAccountBalance(accountNumber);
        return ResponseEntity.ok(balance);
    }

    @GetMapping("/transactions/{referenceId}")
    public ResponseEntity<List<TransactionDetailResponse>> getTransactions(@PathVariable String referenceId) {
        List<TransactionDetailResponse> txs = ledgerService.getTransactionsByReference(referenceId);
        return ResponseEntity.ok(txs);
    }
}

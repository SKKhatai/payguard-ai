package com.payguard.controller;

import com.payguard.dto.AccountBalanceResponse;
import com.payguard.dto.TransactionDetailResponse;
import com.payguard.service.DoubleEntryLedgerService;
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
        return ResponseEntity.ok(ledgerService.getAccountBalance(accountNumber));
    }

    @GetMapping("/transactions/{referenceId}")
    public ResponseEntity<List<TransactionDetailResponse>> getTransactions(@PathVariable String referenceId) {
        return ResponseEntity.ok(ledgerService.getTransactionsByReference(referenceId));
    }
}

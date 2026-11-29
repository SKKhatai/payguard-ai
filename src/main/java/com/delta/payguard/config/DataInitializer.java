package com.delta.payguard.config;

import com.delta.payguard.model.AccountType;
import com.delta.payguard.model.LedgerAccount;
import com.delta.payguard.repository.LedgerAccountRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

@Component
public class DataInitializer implements CommandLineRunner {

    private final LedgerAccountRepository accountRepository;

    public DataInitializer(LedgerAccountRepository accountRepository) {
        this.accountRepository = accountRepository;
    }

    @Override
    public void run(String... args) {
        createAccountIfNotExists("CUSTOMER_RECEIVABLE", "Customer Receivables (Stripe/Card)", AccountType.ASSET, "USD");
        createAccountIfNotExists("DELTA_TICKET_REVENUE", "Flight Ticket Revenue", AccountType.REVENUE, "USD");
        createAccountIfNotExists("STRIPE_FEES", "Stripe Processing Fees", AccountType.EXPENSE, "USD");
        createAccountIfNotExists("REFUND_PAYABLE", "Customer Refunds Payable", AccountType.LIABILITY, "USD");
    }

    private void createAccountIfNotExists(String accountNumber, String name, AccountType type, String currency) {
        if (accountRepository.findByAccountNumber(accountNumber).isEmpty()) {
            accountRepository.save(new LedgerAccount(accountNumber, name, type, currency));
        }
    }
}

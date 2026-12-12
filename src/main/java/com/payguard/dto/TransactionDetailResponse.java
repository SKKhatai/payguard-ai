package com.payguard.dto;

import com.payguard.model.EntryType;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public record TransactionDetailResponse(
        UUID transactionId,
        String referenceId,
        String description,
        LocalDateTime createdAt,
        List<JournalEntryDto> entries
) {
    public record JournalEntryDto(
            UUID entryId,
            String accountNumber,
            String accountName,
            EntryType entryType,
            BigDecimal amount
    ) {
    }
}

package com.delta.payguard.dto;

import com.delta.payguard.model.EntryType;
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

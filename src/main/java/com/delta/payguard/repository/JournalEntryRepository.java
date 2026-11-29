package com.delta.payguard.repository;

import com.delta.payguard.model.JournalEntry;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface JournalEntryRepository extends JpaRepository<JournalEntry, UUID> {

    List<JournalEntry> findByTransactionId(UUID transactionId);

    List<JournalEntry> findByAccountId(Long accountId);
}

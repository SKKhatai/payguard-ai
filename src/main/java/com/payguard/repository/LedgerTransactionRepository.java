package com.payguard.repository;

import com.payguard.model.LedgerTransaction;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface LedgerTransactionRepository extends JpaRepository<LedgerTransaction, UUID> {

    List<LedgerTransaction> findByReferenceId(String referenceId);

    boolean existsByReferenceId(String referenceId);
}

package com.idempotent.assessment.repository;

import com.idempotent.assessment.entity.Transaction;
import com.idempotent.assessment.entity.TransactionStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;
import java.util.Optional;

@Repository
public interface TransactionRepository extends JpaRepository<Transaction, Long> {
    Optional<Transaction> findByTransactionId(String transactionId);
    Optional<Transaction> findByRequestId(String requestId);
    Optional<Transaction> findTopByAccountIdOrderBySequenceNumberDesc(String accountId);
    List<Transaction> findByStatus(TransactionStatus status);

    @Query("SELECT t.status AS status, COUNT(t) AS count FROM Transaction t GROUP BY t.status")
    List<StatusCount> countByStatus();

    interface StatusCount {
        TransactionStatus getStatus();
        Long getCount();
    }
}

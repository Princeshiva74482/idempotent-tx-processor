package com.idempotent.assessment.facade;

import com.idempotent.assessment.dto.request.TransactionRequest;
import com.idempotent.assessment.dto.response.TransactionResponse;
import com.idempotent.assessment.entity.Transaction;
import com.idempotent.assessment.entity.TransactionStatus;
import com.idempotent.assessment.exception.DuplicateTransactionException;
import com.idempotent.assessment.exception.TransactionNotFoundException;
import com.idempotent.assessment.mapper.TransactionMapper;
import com.idempotent.assessment.repository.TransactionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Facade service for idempotent transaction processing.
 *
 * <p>Implements the core business logic for processing financial transactions with full
 * idempotency guarantees. Handles duplicate detection at both the request level (requestId)
 * and the business level (transactionId), manages the full transaction lifecycle state machine,
 * and supports retryable failure handling via a scheduled retry mechanism.</p>
 *
 * <p><b>Out-of-order strategy:</b> Accept and log. Transactions arriving with a sequenceNumber
 * lower than the last seen for the account are accepted and flagged via a WARNING log.
 * This supports eventual consistency and audit trails. A stricter strategy (reject or buffer)
 * can be enabled via configuration in a future iteration.</p>
 *
 * <p><b>Transaction lifecycle:</b> RECEIVED → PROCESSING → PROCESSED | RETRY_PENDING | FAILED</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TransactionFacade {

    @Value("${app.retry.max-attempts:3}")
    private int maxRetryAttempts;

    private final TransactionRepository transactionRepository;
    private final TransactionMapper transactionMapper;

    /**
     * Processes a transaction request idempotently.
     *
     * <p>Performs idempotency checks on {@code requestId} and {@code transactionId} before
     * processing. Saves the transaction as RECEIVED, transitions to PROCESSING, then to
     * PROCESSED, RETRY_PENDING, or FAILED based on the outcome.</p>
     *
     * @param request the transaction request containing all required fields
     * @return the transaction response with the final status
     * @throws DuplicateTransactionException if the requestId or transactionId already exists
     */
    @Transactional
    public TransactionResponse process(TransactionRequest request) {
        log.info("Processing transaction request: {} for account: ***{}", request.getTransactionId(),
                maskId(request.getAccountId()));

        // 1. Idempotency Check (requestId)
        Optional<Transaction> existingByRequest = transactionRepository.findByRequestId(request.getRequestId());
        if (existingByRequest.isPresent()) {
            log.info("Duplicate request detected for requestId: {}. Throwing DuplicateTransactionException.", request.getRequestId());
            throw new DuplicateTransactionException(
                    "Request with requestId '" + request.getRequestId() + "' was already processed. Status: " + existingByRequest.get().getStatus());
        }

        // 2. Business Duplicate Check (transactionId)
        Optional<Transaction> existingByBusinessId = transactionRepository.findByTransactionId(request.getTransactionId());
        if (existingByBusinessId.isPresent()) {
            log.warn("Business transactionId already exists: {}. Throwing DuplicateTransactionException.", request.getTransactionId());
            throw new DuplicateTransactionException(
                    "Transaction with transactionId '" + request.getTransactionId() + "' already exists.");
        }

        // 3. Out-of-order Check (accept-and-log strategy — see comment above class)
        checkOrdering(request);

        // 4. Save as RECEIVED first, then transition to PROCESSING
        Transaction transaction = transactionMapper.toEntity(request);
        transaction.setStatus(TransactionStatus.RECEIVED);
        transaction.setRetryCount(0);
        transaction = transactionRepository.save(transaction);

        transaction.setStatus(TransactionStatus.PROCESSING);
        transaction = transactionRepository.save(transaction);

        try {
            // 5. Simulate Processing Logic (e.g., calling downstream, updating balance)
            simulateProcessing(transaction);
            transaction.setStatus(TransactionStatus.PROCESSED);
        } catch (Exception e) {
            log.error("Error processing transaction {}: {}", request.getTransactionId(), e.getMessage());
            if (isRetryable(e)) {
                transaction.setStatus(TransactionStatus.RETRY_PENDING);
            } else {
                transaction.setStatus(TransactionStatus.FAILED);
            }
        }

        transaction = transactionRepository.save(transaction);
        return transactionMapper.toResponse(transaction);
    }

    /**
     * Retries all transactions in RETRY_PENDING status.
     *
     * <p>Called by the {@link com.idempotent.assessment.config.RetryScheduler} on a fixed schedule.
     * Transactions that have exceeded {@code app.retry.max-attempts} are permanently marked FAILED.
     * Retryable failures increment the retry count and remain RETRY_PENDING.</p>
     */
    @Transactional
    public void retryPendingTransactions() {
        List<Transaction> pending = transactionRepository.findByStatus(TransactionStatus.RETRY_PENDING);
        log.info("Retry scheduler: found {} RETRY_PENDING transactions", pending.size());
        for (Transaction tx : pending) {
            if (tx.getRetryCount() >= maxRetryAttempts) {
                log.warn("Transaction {} exceeded max retry attempts ({}). Marking as FAILED.", tx.getTransactionId(), maxRetryAttempts);
                tx.setStatus(TransactionStatus.FAILED);
                transactionRepository.save(tx);
                continue;
            }
            tx.setRetryCount(tx.getRetryCount() + 1);
            tx.setStatus(TransactionStatus.PROCESSING);
            transactionRepository.save(tx);
            try {
                simulateProcessing(tx);
                tx.setStatus(TransactionStatus.PROCESSED);
                log.info("Retry succeeded for transaction {} on attempt {}", tx.getTransactionId(), tx.getRetryCount());
            } catch (Exception e) {
                log.warn("Retry attempt {} failed for transaction {}: {}", tx.getRetryCount(), tx.getTransactionId(), e.getMessage());
                tx.setStatus(isRetryable(e) ? TransactionStatus.RETRY_PENDING : TransactionStatus.FAILED);
            }
            transactionRepository.save(tx);
        }
    }

    private void checkOrdering(TransactionRequest request) {
        transactionRepository.findTopByAccountIdOrderBySequenceNumberDesc(request.getAccountId())
                .ifPresent(lastTx -> {
                    if (request.getSequenceNumber() <= lastTx.getSequenceNumber()) {
                        log.warn("Out-of-order transaction detected for account ***{}. Expected sequence > {}, got {}",
                                maskId(request.getAccountId()), lastTx.getSequenceNumber(), request.getSequenceNumber());
                    }
                });
    }

    private String maskId(String id) {
        if (id == null || id.length() <= 4) return "****";
        return id.substring(id.length() - 4);
    }

    private void simulateProcessing(Transaction transaction) throws Exception {
        // Simulate transient failure for retryable scenario
        if ("RETRY_ME".equals(transaction.getTransactionId())) {
            throw new RuntimeException("Simulated transient failure");
        }
        // Simulate permanent failure
        if ("FAIL_ME".equals(transaction.getTransactionId())) {
            throw new IllegalArgumentException("Simulated permanent failure");
        }
        
        // Simulate some work
        Thread.sleep(100);
    }

    private boolean isRetryable(Exception e) {
        // Simple logic: RuntimeException is retryable, IllegalArgumentException is not.
        return !(e instanceof IllegalArgumentException);
    }
    
    /**
     * Retrieves the current status of a transaction by its business transactionId.
     *
     * @param transactionId the business transaction identifier
     * @return the transaction response
     * @throws TransactionNotFoundException if no transaction exists with the given id
     */
    @Transactional(readOnly = true)
    public TransactionResponse getTransactionStatus(String transactionId) {
        return transactionRepository.findByTransactionId(transactionId)
                .map(transactionMapper::toResponse)
                .orElseThrow(() -> new TransactionNotFoundException("Transaction not found: " + transactionId));
    }

    /**
     * Returns all transactions in the system.
     *
     * @return list of all transaction responses
     */
    @Transactional(readOnly = true)
    public List<TransactionResponse> getAllTransactions() {
        return transactionRepository.findAll().stream()
                .map(transactionMapper::toResponse)
                .collect(Collectors.toList());
    }

    /**
     * Returns a summary of transaction counts grouped by status.
     *
     * <p>Uses a database-level GROUP BY query for efficiency — does not load all rows into memory.</p>
     *
     * @return map of TransactionStatus to count
     */
    @Transactional(readOnly = true)
    public Map<TransactionStatus, Long> getProcessingSummary() {
        return transactionRepository.countByStatus().stream()
                .collect(Collectors.toMap(
                        TransactionRepository.StatusCount::getStatus,
                        TransactionRepository.StatusCount::getCount
                ));
    }
}

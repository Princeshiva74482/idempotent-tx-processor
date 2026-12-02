package com.idempotent.assessment.config;

import com.idempotent.assessment.facade.TransactionFacade;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Scheduled job that polls for RETRY_PENDING transactions and re-attempts processing.
 * Runs every 30 seconds. Transactions that exceed MAX_RETRY_ATTEMPTS are marked FAILED.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RetryScheduler {

    private final TransactionFacade transactionFacade;

    @Scheduled(fixedDelayString = "${app.retry.fixed-delay-ms:30000}")
    public void retryPendingTransactions() {
        log.debug("RetryScheduler triggered");
        transactionFacade.retryPendingTransactions();
    }
}

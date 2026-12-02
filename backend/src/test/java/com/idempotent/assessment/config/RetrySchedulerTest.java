package com.idempotent.assessment.config;

import com.idempotent.assessment.facade.TransactionFacade;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class RetrySchedulerTest {

    @Mock
    private TransactionFacade transactionFacade;

    @InjectMocks
    private RetryScheduler retryScheduler;

    @Test
    void retryPendingTransactions_delegatesToFacade() {
        retryScheduler.retryPendingTransactions();
        verify(transactionFacade, times(1)).retryPendingTransactions();
    }
}

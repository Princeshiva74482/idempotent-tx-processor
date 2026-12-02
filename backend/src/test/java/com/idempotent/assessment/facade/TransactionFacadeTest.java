package com.idempotent.assessment.facade;

import com.idempotent.assessment.dto.request.TransactionRequest;
import com.idempotent.assessment.dto.response.TransactionResponse;
import com.idempotent.assessment.entity.Transaction;
import com.idempotent.assessment.entity.TransactionStatus;
import com.idempotent.assessment.entity.TransactionType;
import com.idempotent.assessment.exception.DuplicateTransactionException;
import com.idempotent.assessment.exception.TransactionNotFoundException;
import com.idempotent.assessment.mapper.TransactionMapper;
import com.idempotent.assessment.repository.TransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TransactionFacadeTest {

    @Mock
    private TransactionRepository transactionRepository;

    @Mock
    private TransactionMapper transactionMapper;

    private TransactionFacade transactionFacade;

    private TransactionRequest request;
    private Transaction transaction;
    private TransactionResponse response;

    @BeforeEach
    void setUp() {
        transactionFacade = new TransactionFacade(transactionRepository, transactionMapper);
        ReflectionTestUtils.setField(transactionFacade, "maxRetryAttempts", 3);

        request = TransactionRequest.builder()
                .transactionId("TX123")
                .accountId("ACC456")
                .transactionType(TransactionType.CREDIT)
                .amount(new BigDecimal("100.00"))
                .currency("USD")
                .sequenceNumber(1L)
                .requestId("REQ789")
                .build();

        transaction = Transaction.builder()
                .transactionId("TX123")
                .accountId("ACC456")
                .transactionType(TransactionType.CREDIT)
                .amount(new BigDecimal("100.00"))
                .currency("USD")
                .sequenceNumber(1L)
                .requestId("REQ789")
                .status(TransactionStatus.RECEIVED)
                .retryCount(0)
                .build();

        response = TransactionResponse.builder()
                .transactionId("TX123")
                .status(TransactionStatus.PROCESSED)
                .build();
    }

    @Test
    void process_newTransaction_success() {
        when(transactionRepository.findByRequestId(anyString())).thenReturn(Optional.empty());
        when(transactionRepository.findByTransactionId(anyString())).thenReturn(Optional.empty());
        when(transactionRepository.findTopByAccountIdOrderBySequenceNumberDesc(anyString())).thenReturn(Optional.empty());
        when(transactionMapper.toEntity(any())).thenReturn(transaction);
        when(transactionRepository.save(any())).thenReturn(transaction);
        when(transactionMapper.toResponse(any())).thenReturn(response);

        TransactionResponse result = transactionFacade.process(request);

        assertNotNull(result);
        assertEquals(TransactionStatus.PROCESSED, transaction.getStatus());
        verify(transactionRepository, times(3)).save(any());
    }

    @Test
    void process_duplicateRequestId_throwsDuplicateTransactionException() {
        when(transactionRepository.findByRequestId(request.getRequestId())).thenReturn(Optional.of(transaction));

        assertThrows(DuplicateTransactionException.class, () -> transactionFacade.process(request));
        verify(transactionRepository, never()).save(any());
        verify(transactionRepository, never()).findByTransactionId(anyString());
    }

    @Test
    void process_duplicateBusinessId_throwsDuplicateTransactionException() {
        when(transactionRepository.findByRequestId(anyString())).thenReturn(Optional.empty());
        when(transactionRepository.findByTransactionId(request.getTransactionId())).thenReturn(Optional.of(transaction));

        assertThrows(DuplicateTransactionException.class, () -> transactionFacade.process(request));
        verify(transactionRepository, never()).save(any());
    }

    @Test
    void process_retryableFailure_marksRetryPending() {
        request.setTransactionId("RETRY_ME");
        transaction.setTransactionId("RETRY_ME");

        when(transactionRepository.findByRequestId(anyString())).thenReturn(Optional.empty());
        when(transactionRepository.findByTransactionId(anyString())).thenReturn(Optional.empty());
        when(transactionRepository.findTopByAccountIdOrderBySequenceNumberDesc(anyString())).thenReturn(Optional.empty());
        when(transactionMapper.toEntity(any())).thenReturn(transaction);
        when(transactionRepository.save(any())).thenReturn(transaction);
        when(transactionMapper.toResponse(any())).thenReturn(response);

        transactionFacade.process(request);

        assertEquals(TransactionStatus.RETRY_PENDING, transaction.getStatus());
    }

    @Test
    void process_permanentFailure_marksAsFailed() {
        request.setTransactionId("FAIL_ME");
        transaction.setTransactionId("FAIL_ME");

        when(transactionRepository.findByRequestId(anyString())).thenReturn(Optional.empty());
        when(transactionRepository.findByTransactionId(anyString())).thenReturn(Optional.empty());
        when(transactionRepository.findTopByAccountIdOrderBySequenceNumberDesc(anyString())).thenReturn(Optional.empty());
        when(transactionMapper.toEntity(any())).thenReturn(transaction);
        when(transactionRepository.save(any())).thenReturn(transaction);
        when(transactionMapper.toResponse(any())).thenReturn(response);

        transactionFacade.process(request);

        assertEquals(TransactionStatus.FAILED, transaction.getStatus());
    }

    @Test
    void process_outOfOrderSequence_logsWarningAndContinues() {
        Transaction lastTx = Transaction.builder().sequenceNumber(10L).build();
        request.setSequenceNumber(3L);

        when(transactionRepository.findByRequestId(anyString())).thenReturn(Optional.empty());
        when(transactionRepository.findByTransactionId(anyString())).thenReturn(Optional.empty());
        when(transactionRepository.findTopByAccountIdOrderBySequenceNumberDesc(anyString())).thenReturn(Optional.of(lastTx));
        when(transactionMapper.toEntity(any())).thenReturn(transaction);
        when(transactionRepository.save(any())).thenReturn(transaction);
        when(transactionMapper.toResponse(any())).thenReturn(response);

        TransactionResponse result = transactionFacade.process(request);

        assertNotNull(result);
        assertEquals(TransactionStatus.PROCESSED, transaction.getStatus());
    }

    @Test
    void getTransactionStatus_found_returnsResponse() {
        when(transactionRepository.findByTransactionId("TX123")).thenReturn(Optional.of(transaction));
        when(transactionMapper.toResponse(transaction)).thenReturn(response);

        TransactionResponse result = transactionFacade.getTransactionStatus("TX123");

        assertNotNull(result);
        assertEquals("TX123", result.getTransactionId());
    }

    @Test
    void getTransactionStatus_notFound_throwsTransactionNotFoundException() {
        when(transactionRepository.findByTransactionId("UNKNOWN")).thenReturn(Optional.empty());

        assertThrows(TransactionNotFoundException.class, () -> transactionFacade.getTransactionStatus("UNKNOWN"));
    }

    @Test
    void getAllTransactions_returnsMappedList() {
        when(transactionRepository.findAll()).thenReturn(List.of(transaction));
        when(transactionMapper.toResponse(transaction)).thenReturn(response);

        List<TransactionResponse> result = transactionFacade.getAllTransactions();

        assertEquals(1, result.size());
        assertEquals("TX123", result.get(0).getTransactionId());
    }

    @Test
    void getProcessingSummary_returnsDbGroupedCounts() {
        TransactionRepository.StatusCount statusCount = new TransactionRepository.StatusCount() {
            public TransactionStatus getStatus() { return TransactionStatus.PROCESSED; }
            public Long getCount() { return 5L; }
        };
        when(transactionRepository.countByStatus()).thenReturn(List.of(statusCount));

        var summary = transactionFacade.getProcessingSummary();

        assertEquals(1, summary.size());
        assertEquals(5L, summary.get(TransactionStatus.PROCESSED));
        verify(transactionRepository).countByStatus();
        verify(transactionRepository, never()).findAll();
    }

    @Test
    void retryPendingTransactions_belowMaxRetries_retriesAndProcesses() {
        Transaction retryTx = Transaction.builder()
                .transactionId("TX-RETRY")
                .status(TransactionStatus.RETRY_PENDING)
                .retryCount(0)
                .build();

        when(transactionRepository.findByStatus(TransactionStatus.RETRY_PENDING)).thenReturn(List.of(retryTx));
        when(transactionRepository.save(any())).thenReturn(retryTx);

        transactionFacade.retryPendingTransactions();

        assertEquals(TransactionStatus.PROCESSED, retryTx.getStatus());
        assertEquals(1, retryTx.getRetryCount());
        verify(transactionRepository, atLeast(2)).save(retryTx);
    }

    @Test
    void retryPendingTransactions_atMaxRetries_marksAsFailed() {
        Transaction retryTx = Transaction.builder()
                .transactionId("TX-RETRY")
                .status(TransactionStatus.RETRY_PENDING)
                .retryCount(3)
                .build();

        when(transactionRepository.findByStatus(TransactionStatus.RETRY_PENDING)).thenReturn(List.of(retryTx));
        when(transactionRepository.save(any())).thenReturn(retryTx);

        transactionFacade.retryPendingTransactions();

        assertEquals(TransactionStatus.FAILED, retryTx.getStatus());
        verify(transactionRepository).save(retryTx);
    }

    @Test
    void retryPendingTransactions_retryMeTransaction_staysRetryPending() {
        Transaction retryTx = Transaction.builder()
                .transactionId("RETRY_ME")
                .status(TransactionStatus.RETRY_PENDING)
                .retryCount(1)
                .build();

        when(transactionRepository.findByStatus(TransactionStatus.RETRY_PENDING)).thenReturn(List.of(retryTx));
        when(transactionRepository.save(any())).thenReturn(retryTx);

        transactionFacade.retryPendingTransactions();

        assertEquals(TransactionStatus.RETRY_PENDING, retryTx.getStatus());
    }
}

package com.idempotent.assessment.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.idempotent.assessment.dto.request.TransactionRequest;
import com.idempotent.assessment.dto.response.TransactionResponse;
import com.idempotent.assessment.entity.TransactionStatus;
import com.idempotent.assessment.entity.TransactionType;
import com.idempotent.assessment.exception.DuplicateTransactionException;
import com.idempotent.assessment.exception.GlobalExceptionHandler;
import com.idempotent.assessment.exception.TransactionNotFoundException;
import com.idempotent.assessment.facade.TransactionFacade;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class TransactionControllerTest {

    @Mock
    private TransactionFacade transactionFacade;

    @InjectMocks
    private TransactionController transactionController;

    private MockMvc mockMvc;
    private ObjectMapper objectMapper;
    private TransactionRequest request;
    private TransactionResponse response;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(transactionController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
        objectMapper = new ObjectMapper();

        request = TransactionRequest.builder()
                .transactionId("TX123")
                .accountId("ACC456")
                .transactionType(TransactionType.CREDIT)
                .amount(new BigDecimal("100.00"))
                .currency("USD")
                .sequenceNumber(1L)
                .requestId("REQ789")
                .build();

        response = TransactionResponse.builder()
                .transactionId("TX123")
                .accountId("ACC456")
                .transactionType(TransactionType.CREDIT)
                .amount(new BigDecimal("100.00"))
                .currency("USD")
                .sequenceNumber(1L)
                .requestId("REQ789")
                .status(TransactionStatus.PROCESSED)
                .build();
    }

    @Test
    void processTransaction_success_returns201() throws Exception {
        when(transactionFacade.process(any())).thenReturn(response);

        mockMvc.perform(post("/api/v1/transactions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.transactionId").value("TX123"))
                .andExpect(jsonPath("$.status").value("PROCESSED"));
    }

    @Test
    void processTransaction_duplicateRequestId_returns409() throws Exception {
        when(transactionFacade.process(any())).thenThrow(new DuplicateTransactionException("Duplicate requestId"));

        mockMvc.perform(post("/api/v1/transactions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("Duplicate Transaction"));
    }

    @Test
    void processTransaction_invalidRequest_returns400() throws Exception {
        TransactionRequest invalid = TransactionRequest.builder().build();

        mockMvc.perform(post("/api/v1/transactions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalid)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void getAllTransactions_returnsList() throws Exception {
        when(transactionFacade.getAllTransactions()).thenReturn(List.of(response));

        mockMvc.perform(get("/api/v1/transactions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].transactionId").value("TX123"));
    }

    @Test
    void getTransactionStatus_found_returns200() throws Exception {
        when(transactionFacade.getTransactionStatus("TX123")).thenReturn(response);

        mockMvc.perform(get("/api/v1/transactions/TX123"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.transactionId").value("TX123"));
    }

    @Test
    void getTransactionStatus_notFound_returns404() throws Exception {
        when(transactionFacade.getTransactionStatus(anyString()))
                .thenThrow(new TransactionNotFoundException("Transaction not found: UNKNOWN"));

        mockMvc.perform(get("/api/v1/transactions/UNKNOWN"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("Transaction Not Found"));
    }

    @Test
    void getSummary_returnsMap() throws Exception {
        when(transactionFacade.getProcessingSummary()).thenReturn(Map.of(TransactionStatus.PROCESSED, 5L));

        mockMvc.perform(get("/api/v1/transactions/summary"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.PROCESSED").value(5));
    }
}

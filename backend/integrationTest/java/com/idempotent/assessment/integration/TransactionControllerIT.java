package com.idempotent.assessment.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.idempotent.assessment.dto.request.TransactionRequest;
import com.idempotent.assessment.entity.TransactionType;
import com.idempotent.assessment.repository.TransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@ActiveProfiles("dev")
class TransactionControllerIT {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private TransactionRepository transactionRepository;

    @BeforeEach
    void setUp() {
        transactionRepository.deleteAll();
    }

    @Test
    void postTransaction_newRequest_returns201() throws Exception {
        TransactionRequest request = TransactionRequest.builder()
                .transactionId("IT_TX001")
                .accountId("IT_ACC001")
                .transactionType(TransactionType.CREDIT)
                .amount(new BigDecimal("250.00"))
                .currency("USD")
                .sequenceNumber(1L)
                .requestId("IT_REQ001")
                .build();

        mockMvc.perform(post("/api/v1/transactions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.transactionId").value("IT_TX001"))
                .andExpect(jsonPath("$.status").value("PROCESSED"));
    }

    @Test
    void postTransaction_duplicateRequestId_returns409() throws Exception {
        TransactionRequest request = TransactionRequest.builder()
                .transactionId("IT_TX002")
                .accountId("IT_ACC002")
                .transactionType(TransactionType.DEBIT)
                .amount(new BigDecimal("100.00"))
                .currency("EUR")
                .sequenceNumber(1L)
                .requestId("IT_REQ002")
                .build();

        mockMvc.perform(post("/api/v1/transactions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/transactions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("Duplicate Transaction"));
    }

    @Test
    void postTransaction_duplicateBusinessId_returns409() throws Exception {
        TransactionRequest first = TransactionRequest.builder()
                .transactionId("IT_TX003")
                .accountId("IT_ACC003")
                .transactionType(TransactionType.CREDIT)
                .amount(new BigDecimal("50.00"))
                .currency("GBP")
                .sequenceNumber(1L)
                .requestId("IT_REQ003A")
                .build();

        TransactionRequest second = TransactionRequest.builder()
                .transactionId("IT_TX003")
                .accountId("IT_ACC003")
                .transactionType(TransactionType.CREDIT)
                .amount(new BigDecimal("50.00"))
                .currency("GBP")
                .sequenceNumber(2L)
                .requestId("IT_REQ003B")
                .build();

        mockMvc.perform(post("/api/v1/transactions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(first)))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/transactions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(second)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("Duplicate Transaction"));
    }

    @Test
    void getTransaction_existingId_returns200() throws Exception {
        TransactionRequest request = TransactionRequest.builder()
                .transactionId("IT_TX004")
                .accountId("IT_ACC004")
                .transactionType(TransactionType.CREDIT)
                .amount(new BigDecimal("75.00"))
                .currency("USD")
                .sequenceNumber(1L)
                .requestId("IT_REQ004")
                .build();

        mockMvc.perform(post("/api/v1/transactions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/v1/transactions/IT_TX004"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.transactionId").value("IT_TX004"));
    }

    @Test
    void getTransaction_nonExistingId_returns404() throws Exception {
        mockMvc.perform(get("/api/v1/transactions/NON_EXISTENT"))
                .andExpect(status().isNotFound());
    }
}

package com.idempotent.assessment.exception;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class GlobalExceptionHandlerTest {

    private GlobalExceptionHandler handler;

    @BeforeEach
    void setUp() {
        handler = new GlobalExceptionHandler();
    }

    @Test
    void handleDuplicateTransaction_returns409() {
        DuplicateTransactionException ex = new DuplicateTransactionException("Duplicate requestId: REQ1");
        ResponseEntity<Map<String, Object>> response = handler.handleDuplicateTransaction(ex);

        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        assertEquals("Duplicate Transaction", response.getBody().get("error"));
        assertEquals("Duplicate requestId: REQ1", response.getBody().get("message"));
        assertEquals(409, response.getBody().get("status"));
    }

    @Test
    void handleTransactionNotFound_returns404() {
        TransactionNotFoundException ex = new TransactionNotFoundException("Transaction not found: TX999");
        ResponseEntity<Map<String, Object>> response = handler.handleTransactionNotFound(ex);

        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
        assertEquals("Transaction Not Found", response.getBody().get("error"));
        assertEquals("Transaction not found: TX999", response.getBody().get("message"));
        assertEquals(404, response.getBody().get("status"));
    }

    @Test
    void handleGeneralException_returns500() {
        Exception ex = new RuntimeException("Unexpected error");
        ResponseEntity<Map<String, Object>> response = handler.handleGeneralException(ex);

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
        assertEquals("Unexpected error", response.getBody().get("message"));
        assertEquals(500, response.getBody().get("status"));
    }

    @Test
    void handleValidationExceptions_returns400WithFieldErrors() {
        MethodArgumentNotValidException ex = mock(MethodArgumentNotValidException.class);
        BindingResult bindingResult = mock(BindingResult.class);
        FieldError fieldError = new FieldError("transactionRequest", "transactionId", "must not be blank");

        when(ex.getBindingResult()).thenReturn(bindingResult);
        when(bindingResult.getAllErrors()).thenReturn(List.of(fieldError));

        ResponseEntity<Map<String, Object>> response = handler.handleValidationExceptions(ex);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertEquals(400, response.getBody().get("status"));
        @SuppressWarnings("unchecked")
        Map<String, String> errors = (Map<String, String>) response.getBody().get("errors");
        assertNotNull(errors);
        assertEquals("must not be blank", errors.get("transactionId"));
    }
}

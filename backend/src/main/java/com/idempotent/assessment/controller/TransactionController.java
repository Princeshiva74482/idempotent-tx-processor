package com.idempotent.assessment.controller;

import com.idempotent.assessment.dto.request.TransactionRequest;
import com.idempotent.assessment.dto.response.TransactionResponse;
import com.idempotent.assessment.entity.TransactionStatus;
import com.idempotent.assessment.facade.TransactionFacade;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * REST controller exposing transaction processing and query endpoints.
 *
 * <p>All write operations are idempotent — submitting the same {@code requestId} twice
 * returns HTTP 409 CONFLICT instead of creating a duplicate record.</p>
 */
@RestController
@RequestMapping("/api/v1/transactions")
@RequiredArgsConstructor
@Tag(name = "Transaction Management", description = "Endpoints for processing and monitoring transactions")
public class TransactionController {

    private final TransactionFacade transactionFacade;

    /**
     * Submits a new transaction for idempotent processing.
     *
     * @param request the transaction payload
     * @return HTTP 201 with the processed transaction, or HTTP 409 if duplicate
     */
    @PostMapping
    @Operation(summary = "Process a new transaction request idempotently")
    public ResponseEntity<TransactionResponse> processTransaction(@Valid @RequestBody TransactionRequest request) {
        return ResponseEntity.status(org.springframework.http.HttpStatus.CREATED)
                .body(transactionFacade.process(request));
    }

    /**
     * Returns all transactions stored in the system.
     *
     * @return HTTP 200 with list of all transactions
     */
    @GetMapping
    @Operation(summary = "Get all transactions")
    public ResponseEntity<List<TransactionResponse>> getAllTransactions() {
        return ResponseEntity.ok(transactionFacade.getAllTransactions());
    }

    /**
     * Returns the current status of a transaction by its business transactionId.
     *
     * @param transactionId the business transaction identifier
     * @return HTTP 200 with the transaction, or HTTP 404 if not found
     */
    @GetMapping("/{transactionId}")
    @Operation(summary = "Get the status of a transaction by its business ID")
    public ResponseEntity<TransactionResponse> getTransactionStatus(@PathVariable String transactionId) {
        return ResponseEntity.ok(transactionFacade.getTransactionStatus(transactionId));
    }

    /**
     * Returns a count of transactions grouped by their current status.
     *
     * @return HTTP 200 with a map of status to count
     */
    @GetMapping("/summary")
    @Operation(summary = "Get a summary of all transaction processing statuses")
    public ResponseEntity<Map<TransactionStatus, Long>> getSummary() {
        return ResponseEntity.ok(transactionFacade.getProcessingSummary());
    }
}

package com.idempotent.assessment.acceptance;

import com.idempotent.assessment.dto.request.TransactionRequest;
import com.idempotent.assessment.dto.response.TransactionResponse;
import com.idempotent.assessment.entity.TransactionType;
import com.idempotent.assessment.exception.DuplicateTransactionException;
import com.idempotent.assessment.facade.TransactionFacade;
import com.idempotent.assessment.repository.TransactionRepository;
import io.cucumber.java.Before;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.cucumber.spring.CucumberContextConfiguration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

@CucumberContextConfiguration
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("dev")
public class TransactionStepDefinitions {

    @Autowired
    private TransactionFacade transactionFacade;

    @Autowired
    private TransactionRepository transactionRepository;

    private TransactionRequest request;
    private TransactionResponse response;
    private Exception thrownException;
    private int initialCount;

    @Before
    public void setUp() {
        transactionRepository.deleteAll();
        response = null;
        thrownException = null;
    }

    @Given("a new transaction request with ID {string} and request ID {string}")
    public void a_new_transaction_request_with_id_and_request_id(String txId, String reqId) {
        request = TransactionRequest.builder()
                .transactionId(txId)
                .accountId("ACC1")
                .transactionType(TransactionType.CREDIT)
                .amount(BigDecimal.TEN)
                .currency("USD")
                .sequenceNumber(1L)
                .requestId(reqId)
                .build();
        initialCount = (int) transactionRepository.count();
    }

    @When("the transaction is processed")
    public void the_transaction_is_processed() {
        try {
            response = transactionFacade.process(request);
        } catch (Exception e) {
            thrownException = e;
        }
    }

    @Then("the transaction status should be {string}")
    public void the_transaction_status_should_be(String status) {
        if ("DUPLICATE".equals(status)) {
            assertNotNull(thrownException, "Expected DuplicateTransactionException for duplicate");
            assertInstanceOf(DuplicateTransactionException.class, thrownException);
        } else {
            assertNotNull(response, "Expected a response but got exception: " + thrownException);
            assertEquals(status, response.getStatus().name());
        }
    }

    @Then("the transaction should be saved in the database")
    public void the_transaction_should_be_saved_in_the_database() {
        assertEquals(initialCount + 1, transactionRepository.count());
    }

    @Given("an existing transaction with request ID {string}")
    public void an_existing_transaction_with_request_id(String reqId) {
        a_new_transaction_request_with_id_and_request_id("TX_EXISTING_" + reqId, reqId);
        the_transaction_is_processed();
        initialCount = (int) transactionRepository.count();
    }

    @When("a new transaction request with same request ID {string} is processed")
    public void a_new_transaction_request_with_same_request_id_is_processed(String reqId) {
        request.setRequestId(reqId);
        try {
            response = transactionFacade.process(request);
        } catch (DuplicateTransactionException e) {
            thrownException = e;
        }
    }

    @Then("the existing transaction result should be returned")
    public void the_existing_transaction_result_should_be_returned() {
        assertNotNull(thrownException, "Expected DuplicateTransactionException for duplicate requestId");
        assertInstanceOf(DuplicateTransactionException.class, thrownException);
    }

    @Then("no new transaction should be created")
    public void no_new_transaction_should_be_created() {
        assertEquals(initialCount, transactionRepository.count());
    }

    @Given("an existing transaction with business ID {string}")
    public void an_existing_transaction_with_business_id(String txId) {
        a_new_transaction_request_with_id_and_request_id(txId, "REQ_ORIGINAL_" + txId);
        the_transaction_is_processed();
        initialCount = (int) transactionRepository.count();
    }

    @When("a new transaction request with same business ID {string} but different request ID {string} is processed")
    public void a_new_transaction_request_with_same_business_id_but_different_request_id_is_processed(String txId, String reqId) {
        request = TransactionRequest.builder()
                .transactionId(txId)
                .accountId("ACC1")
                .transactionType(TransactionType.CREDIT)
                .amount(BigDecimal.TEN)
                .currency("USD")
                .sequenceNumber(2L)
                .requestId(reqId)
                .build();
        try {
            response = transactionFacade.process(request);
        } catch (DuplicateTransactionException e) {
            thrownException = e;
        }
    }

}

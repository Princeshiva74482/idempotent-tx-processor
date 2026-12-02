Feature: Idempotent Transaction Processing

  Scenario: Successfully process a new transaction
    Given a new transaction request with ID "TX100" and request ID "REQ100"
    When the transaction is processed
    Then the transaction status should be "PROCESSED"
    And the transaction should be saved in the database

  Scenario: Handle duplicate request idempotently
    Given an existing transaction with request ID "REQ100"
    When a new transaction request with same request ID "REQ100" is processed
    Then the existing transaction result should be returned
    And no new transaction should be created

  Scenario: Detect business duplicate transaction
    Given an existing transaction with business ID "TX100"
    When a new transaction request with same business ID "TX100" but different request ID "REQ200" is processed
    Then the transaction status should be "DUPLICATE"

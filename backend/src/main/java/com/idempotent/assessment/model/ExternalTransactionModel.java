package com.idempotent.assessment.model;

import lombok.Data;
import java.math.BigDecimal;

@Data
public class ExternalTransactionModel {
    private String externalId;
    private String status;
    private BigDecimal amount;
}

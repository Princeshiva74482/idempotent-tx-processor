package com.idempotent.assessment.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.servers.Server;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
public class OpenApiConfig {

    @Value("${server.port:8082}")
    private String serverPort;

    @Bean
    public OpenAPI idempotentTxProcessorOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("Idempotent Transaction Processor API")
                        .description("""
                                REST API for processing financial transactions with full idempotency guarantees.
                                
                                **Idempotency Strategy:**
                                - Each request must include a unique `requestId` (UUID). Sending the same `requestId` again returns the original response without reprocessing.
                                - Each transaction must have a unique `transactionId` (business key). Duplicate business IDs are flagged with status `DUPLICATE`.
                                - Out-of-order sequence numbers are detected and logged per account.
                                
                                **Transaction Statuses:** `RECEIVED`, `PROCESSING`, `PROCESSED`, `DUPLICATE`, `FAILED`, `RETRY_PENDING`
                                """)
                        .version("1.0.0")
                        .contact(new Contact()
                                .name("Assessment Team")
                                .email("assessment@idempotent.com"))
                        .license(new License()
                                .name("Apache 2.0")
                                .url("https://www.apache.org/licenses/LICENSE-2.0")))
                .servers(List.of(
                        new Server()
                                .url("http://localhost:" + serverPort)
                                .description("Local Development Server")
                ));
    }
}

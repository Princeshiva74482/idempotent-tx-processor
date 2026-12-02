package com.idempotent.assessment.repository;

import com.idempotent.assessment.model.ExternalTransactionModel;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

@Component
@RequiredArgsConstructor
public class ExternalServiceClient {

    private final WebClient.Builder webClientBuilder;

    public Mono<ExternalTransactionModel> callExternalService(String txId) {
        // Placeholder for real microservice call
        return webClientBuilder.build()
                .get()
                .uri("http://external-service/api/transactions/{id}", txId)
                .retrieve()
                .bodyToMono(ExternalTransactionModel.class);
    }
}

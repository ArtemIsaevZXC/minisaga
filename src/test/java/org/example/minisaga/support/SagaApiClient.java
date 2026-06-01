package org.example.minisaga.support;

import org.example.minisaga.model.ExecuteSagaRequest;
import org.example.minisaga.model.SagaStep;
import org.example.minisaga.web.dto.SagaExecutionResponse;
import org.example.minisaga.web.dto.SagaStatsResponse;
import org.example.minisaga.web.dto.SagaStatusResponse;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import java.util.List;
import java.util.Map;

/**
 * HTTP-клиент для интеграционных тестов оркестратора.
 */
public class SagaApiClient {

    private final TestRestTemplate rest;
    private final String apiBase;

    public SagaApiClient(TestRestTemplate rest, int port) {
        this.rest = rest;
        this.apiBase = "http://localhost:" + port + "/api/saga";
    }

    public ResponseEntity<SagaExecutionResponse> execute(ExecuteSagaRequest request) {
        return rest.postForEntity(apiBase + "/execute", request, SagaExecutionResponse.class);
    }

    public ResponseEntity<SagaExecutionResponse> executeTemplate(String template, String sagaId, Map<String, Object> payload) {
        String url = apiBase + "/template/" + template + "?sagaId=" + sagaId;
        return rest.exchange(url, HttpMethod.POST, new HttpEntity<>(payload), SagaExecutionResponse.class);
    }

    public ResponseEntity<SagaStatusResponse> status(String sagaId) {
        return rest.getForEntity(apiBase + "/" + sagaId + "/status", SagaStatusResponse.class);
    }

    public ResponseEntity<SagaStatsResponse> stats() {
        return rest.getForEntity(apiBase + "/stats", SagaStatsResponse.class);
    }

    public ResponseEntity<Map<String, Object>> templates() {
        return rest.exchange(
                apiBase + "/templates",
                HttpMethod.GET,
                null,
                new ParameterizedTypeReference<>() {
                }
        );
    }

    public static SagaStep mockStep(String stepId, String actionPath, String compensationPath, int port) {
        String host = "http://localhost:" + port;
        return SagaStep.builder()
                .stepId(stepId)
                .actionUrl(host + actionPath)
                .compensationUrl(host + compensationPath)
                .timeoutSeconds(5)
                .build();
    }

    public static ExecuteSagaRequest request(String sagaId, Map<String, Object> payload, List<SagaStep> steps) {
        return ExecuteSagaRequest.builder()
                .sagaId(sagaId)
                .payload(payload)
                .steps(steps)
                .build();
    }
}

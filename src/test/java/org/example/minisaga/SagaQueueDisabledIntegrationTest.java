package org.example.minisaga;

import org.example.minisaga.support.SagaApiClient;
import org.example.minisaga.web.dto.SagaExecutionResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code saga.queue.capacity=0} — оркестратор не принимает саги.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "saga.queue.capacity=0",
        "saga.queue.concurrency=5"
})
class SagaQueueDisabledIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate restTemplate;

    private SagaApiClient api;

    @BeforeEach
    void setUp() {
        api = new SagaApiClient(restTemplate, port);
    }

    @Test
    @DisplayName("При capacity=0 любой execute возвращает 429")
    void execute_whenQueueDisabled_returns429() {
        ResponseEntity<SagaExecutionResponse> response = api.execute(
                SagaApiClient.request(
                        "disabled-" + UUID.randomUUID(),
                        Map.of("orderId", "X"),
                        List.of(SagaApiClient.mockStep(
                                "booking", "/mock/booking/create", "/mock/booking/cancel", port))
                )
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
    }
}

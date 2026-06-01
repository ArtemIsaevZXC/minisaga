package org.example.minisaga;

import org.example.minisaga.model.SagaStep;
import org.example.minisaga.support.SagaApiClient;
import org.example.minisaga.web.MockTestController;
import org.example.minisaga.web.dto.SagaExecutionResponse;
import org.example.minisaga.web.dto.SagaStatsResponse;
import org.junit.jupiter.api.AfterEach;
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
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Переполнение очереди → HTTP 429.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "saga.queue.concurrency=1",
        "saga.queue.capacity=1"
})
class SagaQueueIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate restTemplate;

    private SagaApiClient api;

    @BeforeEach
    void setUp() {
        api = new SagaApiClient(restTemplate, port);
        MockTestController.holdWorkerUntilReleased();
    }

    @AfterEach
    void tearDown() {
        MockTestController.releaseWorker();
    }

    @Test
    @DisplayName("Третья сага при занятом пуле и полной очереди получает 429")
    void thirdSagaWhenPoolAndQueueBusy_returns429() throws Exception {
        SagaStep blockingStep = SagaStep.builder()
                .stepId("booking")
                .actionUrl("http://localhost:" + port + "/mock/test/slow")
                .compensationUrl("http://localhost:" + port + "/mock/booking/cancel")
                .timeoutSeconds(30)
                .build();

        SagaStep quickStep = SagaApiClient.mockStep(
                "booking", "/mock/booking/create", "/mock/booking/cancel", port);

        CompletableFuture<ResponseEntity<SagaExecutionResponse>> first = CompletableFuture.supplyAsync(() ->
                api.execute(SagaApiClient.request("q-a-" + UUID.randomUUID(), Map.of("orderId", "A"), List.of(blockingStep)))
        );

        waitUntil(() -> stats().getActive() >= 1, "воркер должен выполнять первую сагу");

        CompletableFuture<ResponseEntity<SagaExecutionResponse>> second = CompletableFuture.supplyAsync(() ->
                api.execute(SagaApiClient.request("q-b-" + UUID.randomUUID(), Map.of("orderId", "B"), List.of(blockingStep)))
        );

        waitUntil(() -> stats().getQueued() >= 1, "вторая сага должна стоять в очереди");

        ResponseEntity<SagaExecutionResponse> third = api.execute(
                SagaApiClient.request("q-c-" + UUID.randomUUID(), Map.of("orderId", "C"), List.of(quickStep))
        );

        assertThat(third.getStatusCode())
                .as("active=%s queued=%s", stats().getActive(), stats().getQueued())
                .isEqualTo(HttpStatus.TOO_MANY_REQUESTS);

        MockTestController.releaseWorker();

        assertThat(first.get(15, TimeUnit.SECONDS).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(second.get(15, TimeUnit.SECONDS).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    private SagaStatsResponse stats() {
        ResponseEntity<SagaStatsResponse> response = api.stats();
        assertThat(response.getBody()).isNotNull();
        return response.getBody();
    }

    private void waitUntil(java.util.function.BooleanSupplier condition, String hint) throws InterruptedException {
        for (int i = 0; i < 100; i++) {
            if (condition.getAsBoolean()) {
                return;
            }
            Thread.sleep(50);
        }
        SagaStatsResponse s = stats();
        throw new AssertionError(
                "Timeout: " + hint + " (active=" + s.getActive() + ", queued=" + s.getQueued() + ")"
        );
    }
}

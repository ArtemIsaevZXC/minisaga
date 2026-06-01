package org.example.minisaga;

import org.example.minisaga.model.ExecuteSagaRequest;
import org.example.minisaga.model.SagaStatus;
import org.example.minisaga.model.SagaStep;
import org.example.minisaga.support.SagaApiClient;
import org.example.minisaga.web.dto.SagaExecutionResponse;
import org.example.minisaga.web.dto.SagaStatusResponse;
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

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Интеграционные сценарии оркестратора Saga (реальные HTTP к mock-участникам).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class SagaOrchestratorIntegrationTest {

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
    @DisplayName("Успех: booking + shipment, payload и stepOutputs с дельтой по шагам")
    void successfulSaga_accumulatesPayloadWithStepDeltas() {
        String sagaId = "it-ok-" + UUID.randomUUID();
        Map<String, Object> initial = Map.of("orderId", "ORD-100", "amount", 500);

        ResponseEntity<SagaExecutionResponse> response = api.execute(
                SagaApiClient.request(sagaId, initial, List.of(
                        SagaApiClient.mockStep("booking", "/mock/booking/create", "/mock/booking/cancel", port),
                        SagaApiClient.mockStep("shipment", "/mock/shipment/create", "/mock/shipment/cancel", port)
                ))
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().isSuccess()).isTrue();

        SagaStatusResponse status = api.status(sagaId).getBody();
        assertThat(status).isNotNull();
        assertThat(status.getStatus()).isEqualTo(SagaStatus.COMPLETED);
        assertThat(status.getPayload())
                .containsEntry("orderId", "ORD-100")
                .containsEntry("amount", 500)
                .containsKeys("bookingId", "bookingStatus", "shipmentId", "shipmentStatus");
        assertThat(status.getStepOutputs().get("booking"))
                .containsKeys("bookingId", "bookingStatus")
                .doesNotContainKey("orderId");
        assertThat(status.getStepOutputs().get("shipment"))
                .containsKeys("shipmentId", "shipmentStatus")
                .doesNotContainKey("bookingId");
        assertThat(status.getCompensationLog()).isEmpty();
    }

    @Test
    @DisplayName("Успех: полный заказ с failPayment=false (детерминированный payment)")
    void successfulFullOrder_withExplicitPaymentSuccess() {
        String sagaId = "it-full-" + UUID.randomUUID();
        Map<String, Object> payload = Map.of(
                "orderId", "ORD-200",
                "amount", 1500,
                "failPayment", false
        );

        ResponseEntity<SagaExecutionResponse> response = api.execute(
                SagaApiClient.request(sagaId, payload, List.of(
                        SagaApiClient.mockStep("booking", "/mock/booking/create", "/mock/booking/cancel", port),
                        SagaApiClient.mockStep("payment", "/mock/payment/charge", "/mock/payment/refund", port),
                        SagaApiClient.mockStep("shipment", "/mock/shipment/create", "/mock/shipment/cancel", port)
                ))
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().isSuccess()).isTrue();

        SagaStatusResponse status = api.status(sagaId).getBody();
        assertThat(status.getStatus()).isEqualTo(SagaStatus.COMPLETED);
        assertThat(status.getPayload()).containsKeys("paymentId", "paymentStatus", "shipmentId");
        assertThat(status.getStepOutputs().get("payment"))
                .containsKeys("paymentId", "paymentStatus")
                .doesNotContainKeys("orderId", "bookingId");
    }

    @Test
    @DisplayName("Сбой payment (HTTP 500) → FAILED, компенсация booking")
    void paymentFailure_triggersCompensation() throws InterruptedException {
        String sagaId = "it-fail-" + UUID.randomUUID();
        Map<String, Object> payload = Map.of(
                "orderId", "ORD-9",
                "amount", 100,
                "failPayment", true
        );

        ResponseEntity<SagaExecutionResponse> response = api.execute(
                SagaApiClient.request(sagaId, payload, List.of(
                        SagaApiClient.mockStep("booking", "/mock/booking/create", "/mock/booking/cancel", port),
                        SagaApiClient.mockStep("payment", "/mock/payment/charge", "/mock/payment/refund", port)
                ))
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody().isSuccess()).isFalse();
        assertThat(response.getBody().getMessage()).contains("HTTP 500");

        SagaStatusResponse failed = waitForStatus(sagaId, SagaStatus.COMPENSATED);
        assertThat(failed.getStatus()).isEqualTo(SagaStatus.COMPENSATED);
        assertThat(failed.getStepLog()).hasSize(2);
        assertThat(failed.getStepLog().get(0).isSuccess()).isTrue();
        assertThat(failed.getStepLog().get(1).isSuccess()).isFalse();
        assertThat(failed.getStepLog().get(1).getHttpStatus()).isEqualTo(500);
        assertThat(failed.getCompensationLog()).hasSize(1);
        assertThat(failed.getCompensationLog().get(0).getStepId()).isEqualTo("booking");
        assertThat(failed.getCompensationLog().get(0).isSuccess()).isTrue();
        assertThat(failed.getCompensationLog().get(0).getHttpStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("Дубликат sagaId → 400 Bad Request")
    void duplicateSagaId_returnsBadRequest() {
        String sagaId = "it-dup-" + UUID.randomUUID();
        List<SagaStep> steps = List.of(
                SagaApiClient.mockStep("booking", "/mock/booking/create", "/mock/booking/cancel", port)
        );
        ExecuteSagaRequest request = SagaApiClient.request(sagaId, Map.of("orderId", "X"), steps);

        assertThat(api.execute(request).getStatusCode()).isEqualTo(HttpStatus.OK);
        ResponseEntity<SagaExecutionResponse> second = api.execute(request);

        assertThat(second.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(second.getBody().getMessage()).contains("уже существует");
    }

    @Test
    @DisplayName("Неизвестная сага → 404 Not Found")
    void unknownSaga_returnsNotFound() {
        ResponseEntity<SagaStatusResponse> response = api.status("no-such-saga-" + UUID.randomUUID());
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    @DisplayName("Пустой список шагов → 400 Validation")
    void emptySteps_returnsValidationError() {
        ExecuteSagaRequest request = ExecuteSagaRequest.builder()
                .sagaId("it-invalid-" + UUID.randomUUID())
                .steps(List.of())
                .build();

        ResponseEntity<SagaExecutionResponse> response = api.execute(request);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    @DisplayName("YAML-шаблон order-flow зарегистрирован в /templates")
    void templates_containsOrderFlow() {
        assertThat(api.templates().getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(api.templates().getBody()).containsKey("order-flow");
    }

    @Test
    @DisplayName("Неизвестный шаблон → 400")
    void unknownTemplate_returnsBadRequest() {
        ResponseEntity<SagaExecutionResponse> response = api.executeTemplate(
                "unknown-template",
                "it-bad-tpl",
                Map.of()
        );
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().getMessage()).contains("Шаблон не найден");
    }

    @Test
    @DisplayName("Статистика увеличивает счётчики после выполнения")
    void stats_reflectCompletedSagas() {
        long completedBefore = api.stats().getBody().getCompleted();

        String sagaId = "it-stats-" + UUID.randomUUID();
        api.execute(SagaApiClient.request(sagaId, Map.of("orderId", "S1"), List.of(
                SagaApiClient.mockStep("booking", "/mock/booking/create", "/mock/booking/cancel", port)
        )));

        assertThat(api.stats().getBody().getCompleted()).isGreaterThanOrEqualTo(completedBefore + 1);
    }

    private SagaStatusResponse waitForStatus(String sagaId, SagaStatus expected) throws InterruptedException {
        for (int i = 0; i < 50; i++) {
            SagaStatusResponse body = api.status(sagaId).getBody();
            if (body != null && body.getStatus() == expected) {
                return body;
            }
            Thread.sleep(100);
        }
        SagaStatusResponse last = api.status(sagaId).getBody();
        assertThat(last.getStatus())
                .as("Ожидался статус %s, получен %s", expected, last != null ? last.getStatus() : null)
                .isEqualTo(expected);
        return last;
    }
}

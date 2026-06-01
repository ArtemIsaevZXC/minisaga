package org.example.minisaga.model;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Юнит-тесты накопления payload и дельты stepOutputs.
 */
class SagaContextTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    @DisplayName("stepOutputs содержит только новые поля шага, без повтора orderId")
    void absorbSuccessResponse_recordsOnlyDeltaPerStep() {
        SagaContext context = new SagaContext("s-1", objectMapper, Map.of("orderId", "ORD-1", "amount", 10));

        Map<String, Object> bookingDelta = context.absorbSuccessResponse("booking", """
                {
                  "sagaId": "s-1",
                  "stepId": "booking",
                  "payload": {
                    "orderId": "ORD-1",
                    "amount": 10,
                    "bookingId": "BK-1",
                    "bookingStatus": "BOOKED"
                  }
                }
                """);

        assertThat(bookingDelta).containsOnlyKeys("bookingId", "bookingStatus");
        assertThat(context.getStepOutputs().get("booking")).containsOnlyKeys("bookingId", "bookingStatus");

        Map<String, Object> paymentDelta = context.absorbSuccessResponse("payment", """
                {
                  "payload": {
                    "orderId": "ORD-1",
                    "amount": 10,
                    "bookingId": "BK-1",
                    "bookingStatus": "BOOKED",
                    "paymentId": "PAY-1",
                    "paymentStatus": "CHARGED"
                  }
                }
                """);

        assertThat(paymentDelta).containsOnlyKeys("paymentId", "paymentStatus");
        assertThat(context.getPayload())
                .containsEntry("orderId", "ORD-1")
                .containsEntry("paymentId", "PAY-1");
    }

    @Test
    @DisplayName("toEnvelope не включает служебные steps.* ключи")
    void toEnvelope_usesFlatPayloadOnly() {
        SagaContext context = new SagaContext("s-2", objectMapper, Map.of("orderId", "O1"));
        context.absorbSuccessResponse("booking", """
                {"payload": {"bookingId": "BK-2"}}
                """);

        SagaEnvelope envelope = context.toEnvelope("payment", null);
        assertThat(envelope.getPayload()).containsEntry("orderId", "O1").containsEntry("bookingId", "BK-2");
        assertThat(envelope.getPayload().keySet()).noneMatch(k -> k.startsWith("steps."));
    }
}

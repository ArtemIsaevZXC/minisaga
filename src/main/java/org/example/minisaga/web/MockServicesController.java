package org.example.minisaga.web;

import lombok.extern.slf4j.Slf4j;
import org.example.minisaga.model.SagaEnvelope;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Mock-участники Saga: принимают {@link SagaEnvelope}, возвращают 2xx при успехе и 5xx при сбое.
 */
@Slf4j
@RestController
public class MockServicesController {

    /**
     * Успешное создание бронирования; обогащает payload полем {@code bookingId}.
     */
    @PostMapping("/mock/booking/create")
    public ResponseEntity<Map<String, Object>> bookingCreate(@RequestBody SagaEnvelope envelope) {
        log.info("Mock booking create: sagaId={}, payload={}", envelope.getSagaId(), envelope.getPayload());
        Map<String, Object> payload = enrichedPayload(envelope);
        payload.put("bookingId", "BK-" + UUID.randomUUID().toString().substring(0, 8));
        payload.put("bookingStatus", "BOOKED");
        return ok(envelope, payload);
    }

    /**
     * Компенсация: отмена бронирования.
     */
    @PostMapping("/mock/booking/cancel")
    public ResponseEntity<Map<String, Object>> bookingCancel(@RequestBody SagaEnvelope envelope) {
        log.info("Mock booking cancel: bookingId={}", envelope.getPayload().get("bookingId"));
        Map<String, Object> payload = enrichedPayload(envelope);
        payload.put("bookingStatus", "CANCELLED");
        return ok(envelope, payload);
    }

    /**
     * Списание оплаты.
     * <p>
     * Возвращает HTTP 500, если {@code failPayment=true} в payload;
     * при {@code failPayment=false} — всегда успех; иначе случайно (~50%).
     */
    @PostMapping("/mock/payment/charge")
    public ResponseEntity<Map<String, Object>> paymentCharge(@RequestBody SagaEnvelope envelope) {
        boolean forceFail = Boolean.TRUE.equals(envelope.getPayload().get("failPayment"));
        boolean forceSuccess = Boolean.FALSE.equals(envelope.getPayload().get("failPayment"));
        if (forceFail || (!forceSuccess && ThreadLocalRandom.current().nextBoolean())) {
            log.warn("Mock payment charge FAILED: sagaId={}", envelope.getSagaId());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of(
                            "sagaId", envelope.getSagaId(),
                            "stepId", envelope.getStepId(),
                            "error", "PAYMENT_FAILED"
                    ));
        }
        log.info("Mock payment charge OK: amount={}", envelope.getPayload().get("amount"));
        Map<String, Object> payload = enrichedPayload(envelope);
        payload.put("paymentId", "PAY-" + UUID.randomUUID().toString().substring(0, 8));
        payload.put("paymentStatus", "CHARGED");
        return ok(envelope, payload);
    }

    /**
     * Компенсация: возврат оплаты.
     */
    @PostMapping("/mock/payment/refund")
    public ResponseEntity<Map<String, Object>> paymentRefund(@RequestBody SagaEnvelope envelope) {
        log.info("Mock payment refund: paymentId={}", envelope.getPayload().get("paymentId"));
        Map<String, Object> payload = enrichedPayload(envelope);
        payload.put("paymentStatus", "REFUNDED");
        return ok(envelope, payload);
    }

    /**
     * Успешное создание отправления.
     */
    @PostMapping("/mock/shipment/create")
    public ResponseEntity<Map<String, Object>> shipmentCreate(@RequestBody SagaEnvelope envelope) {
        log.info("Mock shipment create: orderId={}", envelope.getPayload().get("orderId"));
        Map<String, Object> payload = enrichedPayload(envelope);
        payload.put("shipmentId", "SHP-" + UUID.randomUUID().toString().substring(0, 8));
        payload.put("shipmentStatus", "SHIPPED");
        return ok(envelope, payload);
    }

    /**
     * Компенсация: отмена отправления.
     */
    @PostMapping("/mock/shipment/cancel")
    public ResponseEntity<Map<String, Object>> shipmentCancel(@RequestBody SagaEnvelope envelope) {
        log.info("Mock shipment cancel: shipmentId={}", envelope.getPayload().get("shipmentId"));
        Map<String, Object> payload = enrichedPayload(envelope);
        payload.put("shipmentStatus", "CANCELLED");
        return ok(envelope, payload);
    }

    private static Map<String, Object> enrichedPayload(SagaEnvelope envelope) {
        return new LinkedHashMap<>(envelope.getPayload() != null ? envelope.getPayload() : Map.of());
    }

    private static ResponseEntity<Map<String, Object>> ok(SagaEnvelope envelope, Map<String, Object> payload) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("sagaId", envelope.getSagaId());
        body.put("stepId", envelope.getStepId());
        body.put("payload", payload);
        return ResponseEntity.ok(body);
    }
}

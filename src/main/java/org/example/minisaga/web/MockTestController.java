package org.example.minisaga.web;

import org.example.minisaga.model.SagaEnvelope;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Вспомогательные mock-эндпоинты для тестов.
 */
@RestController
public class MockTestController {

    /**
     * Latch для удержания воркера в тесте очереди (429).
     * Тест создаёт новый latch и вызывает {@link #releaseWorker()} после проверок.
     */
    private static volatile CountDownLatch workerHold = new CountDownLatch(0);

    /**
     * Устанавливает latch, на котором блокируется {@link #slow(SagaEnvelope)}.
     */
    public static void holdWorkerUntilReleased() {
        workerHold = new CountDownLatch(1);
    }

    /**
     * Разблокирует воркер, зависший в {@link #slow(SagaEnvelope)}.
     */
    public static void releaseWorker() {
        CountDownLatch latch = workerHold;
        if (latch != null) {
            latch.countDown();
        }
    }

    /**
     * Искусственная задержка для нагрузочных тестов очереди.
     * Длительность берётся из {@code payload.stepDelayMs} (мс), по умолчанию 200, максимум 5000.
     */
    @PostMapping("/mock/test/delay")
    public ResponseEntity<Map<String, Object>> delay(@RequestBody SagaEnvelope envelope) throws InterruptedException {
        int delayMs = resolveDelayMs(envelope);
        if (delayMs > 0) {
            Thread.sleep(delayMs);
        }
        Map<String, Object> payload = new java.util.LinkedHashMap<>(
                envelope.getPayload() != null ? envelope.getPayload() : Map.of());
        payload.put("delayCompletedMs", delayMs);
        Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("sagaId", envelope.getSagaId());
        body.put("stepId", envelope.getStepId());
        body.put("payload", payload);
        return ResponseEntity.ok(body);
    }

    /**
     * Блокирует выполнение, пока тест не вызовет {@link #releaseWorker()}.
     */
    @PostMapping("/mock/test/slow")
    public ResponseEntity<Map<String, Object>> slow(@RequestBody SagaEnvelope envelope) throws InterruptedException {
        CountDownLatch latch = workerHold;
        if (latch != null && latch.getCount() > 0) {
            if (!latch.await(30, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Timed out waiting for test to release worker");
            }
        }
        return ResponseEntity.ok(Map.of(
                "sagaId", envelope.getSagaId(),
                "stepId", envelope.getStepId(),
                "payload", envelope.getPayload() != null ? envelope.getPayload() : Map.of()
        ));
    }

    private static int resolveDelayMs(SagaEnvelope envelope) {
        if (envelope.getPayload() == null) {
            return 200;
        }
        Object raw = envelope.getPayload().get("stepDelayMs");
        if (raw instanceof Number number) {
            return Math.min(5000, Math.max(0, number.intValue()));
        }
        return 200;
    }
}

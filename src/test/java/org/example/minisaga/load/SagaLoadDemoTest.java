package org.example.minisaga.load;

import org.example.minisaga.model.ExecuteSagaRequest;
import org.example.minisaga.model.SagaStep;
import org.example.minisaga.support.SagaApiClient;
import org.example.minisaga.web.dto.SagaExecutionResponse;
import org.example.minisaga.web.dto.SagaStatsResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Нагрузочный демо-прогон с генерацией HTML/JSON отчёта.
 * <p>
 * Запуск: {@code mvn test -Pload-test}
 * <p>
 * Параметры (по умолчанию 500 / 25 / 25%%): {@code -Dload.requests=1000 -Dload.concurrency=40}
 */
@Tag("load")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles({"test", "load"})
class SagaLoadDemoTest {

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate restTemplate;

    @Test
    @DisplayName("Нагрузочный прогон + HTML-отчёт в target/saga-load-report")
    void runLoadTestAndGenerateReport() throws Exception {
        LoadTestConfig config = LoadTestConfig.fromSystemProperties();
        SagaApiClient api = new SagaApiClient(restTemplate, port);

        SagaStatsResponse statsBefore = api.stats().getBody();
        assertThat(statsBefore).isNotNull();

        Instant startedAt = Instant.now();
        List<LoadTestSample> samples = runLoad(api, config, startedAt);
        Instant finishedAt = Instant.now();

        SagaStatsResponse statsAfter = api.stats().getBody();
        assertThat(statsAfter).isNotNull();

        LoadTestReport report = LoadTestMetricsAggregator.aggregate(
                startedAt, finishedAt, config, samples, statsBefore, statsAfter);

        Path htmlPath = new LoadTestReportWriter().write(report);

        System.out.println();
        System.out.println("=== Minisaga — нагрузочный прогон ===");
        System.out.printf("Запросов: %d | Параллелизм: %d | Длительность: %d мс%n",
                report.totalRequests(), config.concurrency(), report.durationMs());
        System.out.printf("Пропускная способность: %.1f RPS | Успешных саг: %d | HTTP 409: %d | HTTP 429: %d%n",
                report.throughputPerSec(), report.sagaSuccessCount(),
                report.httpConflict(), report.httpTooManyRequests());
        System.out.printf("Задержка: средняя=%.0f мс, P95=%d мс, P99=%d мс%n",
                report.latencyAvgMs(), report.latencyP95Ms(), report.latencyP99Ms());
        System.out.println("HTML-отчёт: " + htmlPath.toAbsolutePath());
        System.out.println();

        assertThat(report.totalRequests()).isEqualTo(config.totalRequests());
        assertThat(htmlPath).exists();
    }

    private List<LoadTestSample> runLoad(SagaApiClient api, LoadTestConfig config, Instant testStart) throws Exception {
        List<Callable<LoadTestSample>> tasks = new ArrayList<>();
        for (int i = 0; i < config.totalRequests(); i++) {
            boolean failScenario = ThreadLocalRandom.current().nextDouble() < config.failureRatio();
            String scenario = failScenario ? LoadTestLabels.SCENARIO_FAILURE : LoadTestLabels.SCENARIO_SUCCESS;
            String sagaId = "load-" + i + "-" + UUID.randomUUID().toString().substring(0, 8);
            ExecuteSagaRequest request = buildRequest(sagaId, failScenario, config);
            tasks.add(() -> invoke(api, sagaId, scenario, request, testStart));
        }

        List<LoadTestSample> results = new ArrayList<>(config.totalRequests());
        ExecutorService pool = Executors.newFixedThreadPool(config.concurrency());
        try {
            List<Future<LoadTestSample>> futures = pool.invokeAll(tasks, 10, TimeUnit.MINUTES);
            for (Future<LoadTestSample> f : futures) {
                results.add(f.get());
            }
            return results;
        } finally {
            pool.shutdown();
            pool.awaitTermination(10, TimeUnit.MINUTES);
        }
    }

    private LoadTestSample invoke(
            SagaApiClient api,
            String sagaId,
            String scenario,
            ExecuteSagaRequest request,
            Instant testStart
    ) {
        long start = System.nanoTime();
        try {
            ResponseEntity<SagaExecutionResponse> response = api.execute(request);
            long ms = (System.nanoTime() - start) / 1_000_000;
            long offsetMs = Instant.now().toEpochMilli() - testStart.toEpochMilli();
            int status = response.getStatusCode().value();
            boolean success = response.getBody() != null && response.getBody().isSuccess();
            String msg = response.getBody() != null ? response.getBody().getMessage() : "";
            return new LoadTestSample(sagaId, scenario, status, success, ms, offsetMs, abbreviate(msg));
        } catch (Exception e) {
            long ms = (System.nanoTime() - start) / 1_000_000;
            long offsetMs = Instant.now().toEpochMilli() - testStart.toEpochMilli();
            return new LoadTestSample(sagaId, scenario, 0, false, ms, offsetMs, e.getMessage());
        }
    }

    private ExecuteSagaRequest buildRequest(String sagaId, boolean failScenario, LoadTestConfig config) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("orderId", "ORD-L");
        if (config.stepDelayMs() > 0) {
            payload.put("stepDelayMs", config.stepDelayMs());
        }

        List<SagaStep> steps = new ArrayList<>();
        if (config.stepDelayMs() > 0) {
            steps.add(SagaApiClient.mockStep(
                    "delay", "/mock/test/delay", "/mock/booking/cancel", port));
        }

        if (failScenario) {
            payload.put("amount", 100);
            payload.put("failPayment", true);
            steps.add(SagaApiClient.mockStep("booking", "/mock/booking/create", "/mock/booking/cancel", port));
            steps.add(SagaApiClient.mockStep("payment", "/mock/payment/charge", "/mock/payment/refund", port));
            return SagaApiClient.request(sagaId, payload, steps);
        }

        payload.put("amount", 200);
        payload.put("failPayment", false);
        steps.add(SagaApiClient.mockStep("booking", "/mock/booking/create", "/mock/booking/cancel", port));
        steps.add(SagaApiClient.mockStep("shipment", "/mock/shipment/create", "/mock/shipment/cancel", port));
        return SagaApiClient.request(sagaId, payload, steps);
    }

    private static String abbreviate(String msg) {
        if (msg == null) {
            return "";
        }
        return msg.length() > 120 ? msg.substring(0, 120) + "…" : msg;
    }
}

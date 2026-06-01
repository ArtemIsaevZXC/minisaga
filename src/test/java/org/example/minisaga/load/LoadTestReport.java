package org.example.minisaga.load;

import org.example.minisaga.web.dto.SagaStatsResponse;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Агрегированные метрики нагрузочного прогона для отчёта.
 */
public record LoadTestReport(
        Instant startedAt,
        Instant finishedAt,
        long durationMs,
        LoadTestConfig config,
        int totalRequests,
        int httpOk,
        int httpConflict,
        int httpTooManyRequests,
        int httpBadRequest,
        int httpOther,
        int sagaSuccessCount,
        double throughputPerSec,
        long latencyMinMs,
        long latencyMaxMs,
        double latencyAvgMs,
        long latencyP50Ms,
        long latencyP95Ms,
        long latencyP99Ms,
        Map<String, Long> latencyHistogram,
        Map<String, Integer> byScenario,
        SagaStatsResponse statsBefore,
        SagaStatsResponse statsAfter,
        List<LoadTestSample> samples
) {
}

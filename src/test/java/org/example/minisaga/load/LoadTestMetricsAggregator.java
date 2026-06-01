package org.example.minisaga.load;

import org.example.minisaga.web.dto.SagaStatsResponse;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Агрегация сырых замеров в {@link LoadTestReport}.
 */
public final class LoadTestMetricsAggregator {

    private LoadTestMetricsAggregator() {
    }

    public static LoadTestReport aggregate(
            Instant startedAt,
            Instant finishedAt,
            LoadTestConfig config,
            List<LoadTestSample> samples,
            SagaStatsResponse statsBefore,
            SagaStatsResponse statsAfter
    ) {
        long durationMs = finishedAt.toEpochMilli() - startedAt.toEpochMilli();
        List<Long> latencies = samples.stream().map(LoadTestSample::latencyMs).sorted().toList();

        int httpOk = 0;
        int httpConflict = 0;
        int http429 = 0;
        int http400 = 0;
        int httpOther = 0;
        int sagaOk = 0;

        for (LoadTestSample s : samples) {
            switch (s.httpStatus()) {
                case 200 -> httpOk++;
                case 409 -> httpConflict++;
                case 429 -> http429++;
                case 400 -> http400++;
                default -> httpOther++;
            }
            if (s.sagaSuccess()) {
                sagaOk++;
            }
        }

        Map<String, Integer> byScenario = samples.stream()
                .collect(Collectors.groupingBy(LoadTestSample::scenario, Collectors.summingInt(x -> 1)));

        double throughput = durationMs > 0 ? samples.size() * 1000.0 / durationMs : 0;

        return new LoadTestReport(
                startedAt,
                finishedAt,
                durationMs,
                config,
                samples.size(),
                httpOk,
                httpConflict,
                http429,
                http400,
                httpOther,
                sagaOk,
                throughput,
                latencies.isEmpty() ? 0 : latencies.get(0),
                latencies.isEmpty() ? 0 : latencies.get(latencies.size() - 1),
                latencies.stream().mapToLong(Long::longValue).average().orElse(0),
                percentile(latencies, 50),
                percentile(latencies, 95),
                percentile(latencies, 99),
                buildHistogram(latencies),
                byScenario,
                statsBefore,
                statsAfter,
                List.copyOf(samples)
        );
    }

    private static long percentile(List<Long> sorted, int p) {
        if (sorted.isEmpty()) {
            return 0;
        }
        int index = (int) Math.ceil(p / 100.0 * sorted.size()) - 1;
        index = Math.max(0, Math.min(index, sorted.size() - 1));
        return sorted.get(index);
    }

    private static Map<String, Long> buildHistogram(List<Long> latencies) {
        long[] bounds = {100, 250, 500, 1000, 2000, Long.MAX_VALUE};
        String[] labels = {
                "до 100 мс",
                "101–250 мс",
                "251–500 мс",
                "501–1000 мс",
                "1001–2000 мс",
                "> 2000 мс"
        };
        Map<String, Long> histogram = new LinkedHashMap<>();
        for (String label : labels) {
            histogram.put(label, 0L);
        }
        for (long ms : latencies) {
            for (int i = 0; i < bounds.length; i++) {
                if (ms <= bounds[i]) {
                    histogram.merge(labels[i], 1L, Long::sum);
                    break;
                }
            }
        }
        return histogram;
    }
}

package org.example.minisaga.load;

import org.example.minisaga.web.dto.SagaStatsResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class LoadTestChartBuilderTest {

    @Test
    @DisplayName("Графики строятся из реальных samples и содержат SVG")
    void buildChartsSection_containsSvgFromSamples() {
        Instant start = Instant.parse("2026-01-01T00:00:00Z");
        List<LoadTestSample> samples = List.of(
                new LoadTestSample("a", LoadTestLabels.SCENARIO_SUCCESS, 200, true, 40, 100, "ok"),
                new LoadTestSample("b", LoadTestLabels.SCENARIO_FAILURE, 409, false, 120, 250, "fail"),
                new LoadTestSample("c", LoadTestLabels.SCENARIO_SUCCESS, 200, true, 80, 400, "ok")
        );
        LoadTestReport report = LoadTestMetricsAggregator.aggregate(
                start,
                start.plusMillis(500),
                new LoadTestConfig(3, 2, 0.33, 0, "target/test"),
                samples,
                SagaStatsResponse.builder().build(),
                SagaStatsResponse.builder().totalSubmitted(3).completed(2).failed(1).stored(3).build()
        );

        String html = LoadTestChartBuilder.buildChartsSection(report);

        assertThat(html).contains("<svg");
        assertThat(html).contains("RPS");
        assertThat(html).contains("200");
        assertThat(html).contains("409");
    }
}

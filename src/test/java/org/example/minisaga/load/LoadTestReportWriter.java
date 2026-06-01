package org.example.minisaga.load;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Запись HTML-отчёта нагрузочного теста из шаблонов в {@code src/test/resources/load/}.
 */
public class LoadTestReportWriter {

    private static final String TEMPLATE_REPORT = "/load/report.html";
    private static final String TEMPLATE_BAR_ROW = "/load/report-bar-row.html";

    private static final DateTimeFormatter INSTANT_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
            .withZone(ZoneId.systemDefault());

    private final String reportTemplate;
    private final String barRowTemplate;

    public LoadTestReportWriter() {
        this.reportTemplate = readClasspathResource(TEMPLATE_REPORT);
        this.barRowTemplate = readClasspathResource(TEMPLATE_BAR_ROW);
    }

    public Path write(LoadTestReport report) throws IOException {
        Path dir = Path.of(report.config().reportDir());
        Files.createDirectories(dir);

        Path htmlPath = dir.resolve("report.html");
        Files.writeString(htmlPath, renderReport(report));

        return htmlPath;
    }

    private String renderReport(LoadTestReport r) {
        Map<String, String> vars = new LinkedHashMap<>();
        vars.put("startedAt", INSTANT_FMT.format(r.startedAt()));
        vars.put("finishedAt", INSTANT_FMT.format(r.finishedAt()));
        vars.put("duration", formatDuration(r.durationMs()));
        vars.put("totalRequests", String.valueOf(r.totalRequests()));
        vars.put("throughputRps", formatDouble(r.throughputPerSec(), 1));
        vars.put("sagaSuccessCount", String.valueOf(r.sagaSuccessCount()));
        vars.put("latencyAvg", formatDouble(r.latencyAvgMs(), 0) + " мс");
        vars.put("latencyP95", r.latencyP95Ms() + " мс");
        vars.put("http429", String.valueOf(r.httpTooManyRequests()));
        vars.put("chartsSection", LoadTestChartBuilder.buildChartsSection(r));
        vars.put("latencyHistogramBars", buildHistogramBars(r));
        vars.put("latencyMin", String.valueOf(r.latencyMinMs()));
        vars.put("latencyAvgMs", formatDouble(r.latencyAvgMs(), 1));
        vars.put("latencyP50", String.valueOf(r.latencyP50Ms()));
        vars.put("latencyP95Ms", String.valueOf(r.latencyP95Ms()));
        vars.put("latencyP99", String.valueOf(r.latencyP99Ms()));
        vars.put("latencyMax", String.valueOf(r.latencyMaxMs()));
        vars.put("scenarioRows", buildScenarioRows(r));
        vars.put("statsSubmittedBefore", String.valueOf(r.statsBefore().getTotalSubmitted()));
        vars.put("statsSubmittedAfter", String.valueOf(r.statsAfter().getTotalSubmitted()));
        vars.put("statsFinishedBefore", String.valueOf(r.statsBefore().getTotalFinished()));
        vars.put("statsFinishedAfter", String.valueOf(r.statsAfter().getTotalFinished()));
        vars.put("statsCompletedBefore", String.valueOf(r.statsBefore().getCompleted()));
        vars.put("statsCompletedAfter", String.valueOf(r.statsAfter().getCompleted()));
        vars.put("statsFailedBefore", String.valueOf(r.statsBefore().getFailed()));
        vars.put("statsFailedAfter", String.valueOf(r.statsAfter().getFailed()));
        vars.put("statsQueuedBefore", String.valueOf(r.statsBefore().getQueued()));
        vars.put("statsQueuedAfter", String.valueOf(r.statsAfter().getQueued()));
        vars.put("statsActiveBefore", String.valueOf(r.statsBefore().getActive()));
        vars.put("statsActiveAfter", String.valueOf(r.statsAfter().getActive()));
        vars.put("statsStoredBefore", String.valueOf(r.statsBefore().getStored()));
        vars.put("statsStoredAfter", String.valueOf(r.statsAfter().getStored()));
        vars.put("configRequests", String.valueOf(r.config().totalRequests()));
        vars.put("configConcurrency", String.valueOf(r.config().concurrency()));
        vars.put("configFailurePercent", formatDouble(r.config().failureRatio() * 100, 0));
        return applyTemplate(reportTemplate, vars);
    }

    private String buildHistogramBars(LoadTestReport r) {
        long max = r.latencyHistogram().values().stream().mapToLong(Long::longValue).max().orElse(1L);
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Long> e : r.latencyHistogram().entrySet()) {
            int widthPct = (int) (e.getValue() * 100 / max);
            renderBarRow(sb, e.getKey(), e.getValue().intValue(), widthPct, null);
        }
        return sb.toString();
    }

    private void appendBar(StringBuilder sb, String label, int count, int total, String color) {
        int widthPct = total > 0 ? count * 100 / total : 0;
        renderBarRow(sb, label, count, widthPct, color);
    }

    private void renderBarRow(StringBuilder sb, String label, int count, int widthPct, String color) {
        Map<String, String> vars = new LinkedHashMap<>();
        vars.put("label", label);
        vars.put("widthPct", String.valueOf(widthPct));
        vars.put("count", String.valueOf(count));
        vars.put("color", color != null ? color : "linear-gradient(90deg, #38bdf8, #818cf8)");
        sb.append(applyTemplate(barRowTemplate, vars));
    }

    private static String buildScenarioRows(LoadTestReport r) {
        StringBuilder sb = new StringBuilder();
        r.byScenario().forEach((name, count) ->
                sb.append("<tr><td>")
                        .append(LoadTestLabels.scenario(name))
                        .append("</td><td>")
                        .append(count)
                        .append("</td></tr>")
        );
        return sb.toString();
    }

    private static String applyTemplate(String template, Map<String, String> vars) {
        String result = template;
        for (Map.Entry<String, String> entry : vars.entrySet()) {
            result = result.replace("{{" + entry.getKey() + "}}", entry.getValue());
        }
        return result;
    }

    private static String readClasspathResource(String path) {
        try (InputStream in = LoadTestReportWriter.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("Ресурс не найден: " + path);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Не удалось прочитать шаблон: " + path, e);
        }
    }

    private static String formatDuration(long ms) {
        if (ms < 1000) {
            return ms + " мс";
        }
        return String.format(Locale.forLanguageTag("ru"), "%.2f с", ms / 1000.0);
    }

    private static String formatDouble(double value, int decimals) {
        return String.format(Locale.forLanguageTag("ru"), "%." + decimals + "f", value);
    }
}

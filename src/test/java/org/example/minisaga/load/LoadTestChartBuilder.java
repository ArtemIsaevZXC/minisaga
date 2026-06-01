package org.example.minisaga.load;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * SVG-графики для HTML-отчёта — только по фактическим замерам прогона.
 */
public final class LoadTestChartBuilder {

    private static final int CHART_W = 420;
    private static final int CHART_H = 220;
    private static final int PAD_L = 48;
    private static final int PAD_R = 16;
    private static final int PAD_T = 24;
    private static final int PAD_B = 40;

    private LoadTestChartBuilder() {
    }

    public static String buildChartsSection(LoadTestReport report) {
        return """
                <div class="charts-grid">
                  %s
                  %s
                  %s
                  %s
                </div>
                """.formatted(
                chartCard("Пропускная способность по времени (RPS)", throughputTimeline(report)),
                chartCard("Распределение HTTP-кодов", httpDonut(report)),
                chartCard("Задержка: перцентили (мс)", percentileBars(report)),
                chartCard("Накопительная доля запросов по задержке", latencyEcdf(report))
        );
    }

    private static String chartCard(String title, String svg) {
        return """
                <div class="chart-card">
                  <h3>%s</h3>
                  %s
                </div>
                """.formatted(escapeXml(title), svg);
    }

    /** RPS в корзинах по времени завершения запросов. */
    static String throughputTimeline(LoadTestReport report) {
        List<LoadTestSample> samples = report.samples();
        if (samples.isEmpty()) {
            return emptyChart("Нет замеров");
        }
        long durationMs = Math.max(report.durationMs(), 1);
        int targetBuckets = Math.min(24, Math.max(6, (int) (durationMs / 200)));
        long bucketMs = Math.max(durationMs / targetBuckets, 50);
        int bucketCount = (int) Math.min(32, Math.ceil((double) durationMs / bucketMs));

        double[] rps = new double[bucketCount];
        for (LoadTestSample sample : samples) {
            int idx = (int) Math.min(sample.completedOffsetMs() / bucketMs, bucketCount - 1);
            rps[idx]++;
        }
        for (int i = 0; i < bucketCount; i++) {
            rps[i] = rps[i] * 1000.0 / bucketMs;
        }

        double maxRps = 0;
        for (double v : rps) {
            maxRps = Math.max(maxRps, v);
        }
        if (maxRps <= 0) {
            maxRps = 1;
        }

        int plotW = CHART_W - PAD_L - PAD_R;
        int plotH = CHART_H - PAD_T - PAD_B;
        StringBuilder path = new StringBuilder();
        StringBuilder bars = new StringBuilder();
        double step = (double) plotW / bucketCount;

        for (int i = 0; i < bucketCount; i++) {
            double x = PAD_L + i * step;
            double barW = Math.max(step - 2, 1);
            double h = (rps[i] / maxRps) * plotH;
            double y = PAD_T + plotH - h;
            bars.append(String.format(Locale.US,
                    "<rect x=\"%.1f\" y=\"%.1f\" width=\"%.1f\" height=\"%.1f\" fill=\"#38bdf8\" opacity=\"0.85\" rx=\"2\"/>%n",
                    x + 1, y, barW, h));
            double cx = x + barW / 2;
            double cy = PAD_T + plotH - (rps[i] / maxRps) * plotH;
            if (i == 0) {
                path.append(String.format(Locale.US, "M %.1f %.1f ", cx, cy));
            } else {
                path.append(String.format(Locale.US, "L %.1f %.1f ", cx, cy));
            }
        }

        return svgFrame(
                String.format(Locale.US,
                        "<text x=\"%d\" y=\"%d\" class=\"axis-label\" text-anchor=\"end\">%.1f</text>"
                                + "<text x=\"%d\" y=\"%d\" class=\"axis-label\" text-anchor=\"end\">0</text>"
                                + "<line x1=\"%d\" y1=\"%d\" x2=\"%d\" y2=\"%d\" class=\"axis-line\"/>"
                                + "<line x1=\"%d\" y1=\"%d\" x2=\"%d\" y2=\"%d\" class=\"axis-line\"/>"
                                + "%s"
                                + "<path d=\"%s\" fill=\"none\" stroke=\"#818cf8\" stroke-width=\"2\"/>"
                                + "<text x=\"%d\" y=\"%d\" class=\"axis-title\" text-anchor=\"middle\">Время прогона, с</text>"
                                + "<text x=\"12\" y=\"%d\" class=\"axis-title\" transform=\"rotate(-90 12 %d)\">RPS</text>",
                        PAD_L - 8, PAD_T + 12, maxRps,
                        PAD_L - 8, PAD_T + plotH,
                        PAD_L, PAD_T, PAD_L, PAD_T + plotH,
                        PAD_L, PAD_T + plotH, PAD_L + plotW, PAD_T + plotH,
                        bars,
                        path.toString(),
                        PAD_L + plotW / 2, CHART_H - 8, PAD_T + plotH / 2, PAD_T + plotH / 2)
                        + axisTimeLabels(bucketCount, bucketMs, plotW)
        );
    }

    private static String axisTimeLabels(int bucketCount, long bucketMs, int plotW) {
        StringBuilder sb = new StringBuilder();
        int marks = Math.min(5, bucketCount);
        for (int m = 0; m <= marks; m++) {
            int idx = marks == 0 ? 0 : m * (bucketCount - 1) / marks;
            double sec = idx * bucketMs / 1000.0;
            double x = PAD_L + (double) idx / Math.max(bucketCount - 1, 1) * plotW;
            sb.append(String.format(Locale.US,
                    "<text x=\"%.1f\" y=\"%d\" class=\"axis-label\" text-anchor=\"middle\">%.1f</text>",
                    x, CHART_H - 22, sec));
        }
        return sb.toString();
    }

    static String httpDonut(LoadTestReport report) {
        record Slice(String label, int count, String color) {
        }
        List<Slice> slices = new ArrayList<>();
        if (report.httpOk() > 0) {
            slices.add(new Slice("200", report.httpOk(), "#22c55e"));
        }
        if (report.httpConflict() > 0) {
            slices.add(new Slice("409", report.httpConflict(), "#f59e0b"));
        }
        if (report.httpTooManyRequests() > 0) {
            slices.add(new Slice("429", report.httpTooManyRequests(), "#ef4444"));
        }
        if (report.httpBadRequest() > 0) {
            slices.add(new Slice("400", report.httpBadRequest(), "#94a3b8"));
        }
        if (report.httpOther() > 0) {
            slices.add(new Slice("прочие", report.httpOther(), "#64748b"));
        }
        if (slices.isEmpty()) {
            return emptyChart("Нет HTTP-ответов");
        }

        int total = report.totalRequests();
        double cx = CHART_W / 2.0;
        double cy = CHART_H / 2.0 - 8;
        double outerR = 72;
        double innerR = 44;
        double angle = -90;

        StringBuilder paths = new StringBuilder();
        StringBuilder legend = new StringBuilder("<g class=\"legend\">");
        int legendY = 16;

        for (Slice slice : slices) {
            double sweep = 360.0 * slice.count / total;
            if (sweep <= 0) {
                continue;
            }
            paths.append(donutSegment(cx, cy, outerR, innerR, angle, angle + sweep, slice.color));
            angle += sweep;
            legend.append(String.format(Locale.US,
                    "<rect x=\"%d\" y=\"%d\" width=\"10\" height=\"10\" fill=\"%s\" rx=\"2\"/>"
                            + "<text x=\"%d\" y=\"%d\" class=\"legend-text\">%s — %d (%.0f%%)</text>",
                    CHART_W - 118, legendY, slice.color,
                    CHART_W - 104, legendY + 9, slice.label, slice.count, 100.0 * slice.count / total));
            legendY += 16;
        }
        legend.append("</g>");

        return svgFrame(paths.toString() + legend + String.format(Locale.US,
                "<text x=\"%.0f\" y=\"%.0f\" text-anchor=\"middle\" class=\"donut-center\">%d</text>"
                        + "<text x=\"%.0f\" y=\"%.0f\" text-anchor=\"middle\" class=\"donut-sub\">запросов</text>",
                cx, cy - 2, total, cx, cy + 14));
    }

    static String percentileBars(LoadTestReport report) {
        record Bar(String label, long value) {
        }
        List<Bar> bars = List.of(
                new Bar("min", report.latencyMinMs()),
                new Bar("p50", report.latencyP50Ms()),
                new Bar("p95", report.latencyP95Ms()),
                new Bar("p99", report.latencyP99Ms()),
                new Bar("max", report.latencyMaxMs())
        );
        long max = bars.stream().mapToLong(Bar::value).max().orElse(1);
        if (max <= 0) {
            return emptyChart("Нет данных о задержке");
        }

        int plotW = CHART_W - PAD_L - PAD_R;
        int plotH = CHART_H - PAD_T - PAD_B;
        int n = bars.size();
        double slot = (double) plotW / n;
        StringBuilder rects = new StringBuilder();

        for (int i = 0; i < n; i++) {
            Bar bar = bars.get(i);
            double h = (double) bar.value / max * plotH;
            double x = PAD_L + i * slot + slot * 0.15;
            double w = slot * 0.7;
            double y = PAD_T + plotH - h;
            rects.append(String.format(Locale.US,
                    "<rect x=\"%.1f\" y=\"%.1f\" width=\"%.1f\" height=\"%.1f\" fill=\"url(#barGrad)\" rx=\"3\"/>"
                            + "<text x=\"%.1f\" y=\"%d\" class=\"axis-label\" text-anchor=\"middle\">%s</text>"
                            + "<text x=\"%.1f\" y=\"%.1f\" class=\"bar-value\" text-anchor=\"middle\">%d</text>",
                    x, y, w, h,
                    x + w / 2, CHART_H - 22, bar.label,
                    x + w / 2, y - 6, bar.value));
        }

        return svgFrame(String.format(Locale.US,
                "<defs><linearGradient id=\"barGrad\" x1=\"0\" y1=\"1\" x2=\"0\" y2=\"0\">"
                        + "<stop offset=\"0%%\" stop-color=\"#38bdf8\"/><stop offset=\"100%%\" stop-color=\"#818cf8\"/>"
                        + "</linearGradient></defs>"
                        + "<text x=\"%d\" y=\"%d\" class=\"axis-label\" text-anchor=\"end\">%d</text>"
                        + "<line x1=\"%d\" y1=\"%d\" x2=\"%d\" y2=\"%d\" class=\"axis-line\"/>"
                        + "<line x1=\"%d\" y1=\"%d\" x2=\"%d\" y2=\"%d\" class=\"axis-line\"/>"
                        + "%s",
                PAD_L - 8, PAD_T + 12, max,
                PAD_L, PAD_T, PAD_L, PAD_T + plotH,
                PAD_L, PAD_T + plotH, PAD_L + plotW, PAD_T + plotH,
                rects));
    }

    /**
     * ECDF: по оси X — задержка (мс), по Y — доля запросов с задержкой не выше X (%).
     */
    static String latencyEcdf(LoadTestReport report) {
        List<Long> sorted = report.samples().stream()
                .map(LoadTestSample::latencyMs)
                .sorted()
                .toList();
        if (sorted.isEmpty()) {
            return emptyChart("Нет замеров задержки");
        }

        int plotW = CHART_W - PAD_L - PAD_R;
        int plotH = CHART_H - PAD_T - PAD_B;
        long maxMs = sorted.get(sorted.size() - 1);
        if (maxMs <= 0) {
            maxMs = 1;
        }

        StringBuilder path = new StringBuilder();
        int points = Math.min(sorted.size(), 80);
        for (int i = 0; i < points; i++) {
            int idx = (int) ((long) i * (sorted.size() - 1) / Math.max(points - 1, 1));
            long ms = sorted.get(idx);
            double pct = 100.0 * (idx + 1) / sorted.size();
            double x = PAD_L + (double) ms / maxMs * plotW;
            double y = PAD_T + plotH - pct / 100.0 * plotH;
            if (i == 0) {
                path.append(String.format(Locale.US, "M %.1f %.1f ", (double) PAD_L, y));
            }
            path.append(String.format(Locale.US, "L %.1f %.1f ", x, y));
        }

        StringBuilder yTicks = new StringBuilder();
        for (int pctMark : new int[] {0, 25, 50, 75, 100}) {
            double y = PAD_T + plotH - pctMark / 100.0 * plotH;
            yTicks.append(String.format(Locale.US,
                    "<line x1=\"%d\" y1=\"%.1f\" x2=\"%d\" y2=\"%.1f\" class=\"grid-line\"/>"
                            + "<text x=\"%d\" y=\"%.1f\" class=\"axis-label\" text-anchor=\"end\">%d%%</text>",
                    PAD_L, y, PAD_L + plotW, y,
                    PAD_L - 6, y + 3, pctMark));
        }

        return svgFrame(String.format(Locale.US,
                "<style>.grid-line { stroke: #334155; stroke-width: 1; stroke-dasharray: 4 3; }</style>"
                        + "%s"
                        + "<line x1=\"%d\" y1=\"%d\" x2=\"%d\" y2=\"%d\" class=\"axis-line\"/>"
                        + "<line x1=\"%d\" y1=\"%d\" x2=\"%d\" y2=\"%d\" class=\"axis-line\"/>"
                        + "<path d=\"%s L %d %d L %d %d Z\" fill=\"#38bdf8\" fill-opacity=\"0.2\" stroke=\"none\"/>"
                        + "<path d=\"%s\" fill=\"none\" stroke=\"#38bdf8\" stroke-width=\"2\"/>"
                        + "<text x=\"%d\" y=\"%d\" class=\"axis-title\" text-anchor=\"middle\">Задержка, мс</text>"
                        + "<text x=\"12\" y=\"%d\" class=\"axis-title\" transform=\"rotate(-90 12 %d)\">Доля запросов, %%</text>"
                        + "<text x=\"%d\" y=\"%d\" class=\"axis-label\" text-anchor=\"middle\">0</text>"
                        + "<text x=\"%d\" y=\"%d\" class=\"axis-label\" text-anchor=\"middle\">%d</text>"
                        + "<text x=\"%d\" y=\"%d\" class=\"chart-hint\" text-anchor=\"middle\">Доля запросов с задержкой ≤ значения на оси X</text>",
                yTicks,
                PAD_L, PAD_T, PAD_L, PAD_T + plotH,
                PAD_L, PAD_T + plotH, PAD_L + plotW, PAD_T + plotH,
                path.toString(), PAD_L + plotW, PAD_T + plotH, PAD_L, PAD_T + plotH,
                path.toString(),
                PAD_L + plotW / 2, CHART_H - 8, PAD_T + plotH / 2, PAD_T + plotH / 2,
                PAD_L, CHART_H - 22,
                PAD_L + plotW, CHART_H - 22, maxMs,
                PAD_L + plotW / 2, PAD_T - 6));
    }

    private static String donutSegment(
            double cx, double cy, double outerR, double innerR,
            double startDeg, double endDeg, String color
    ) {
        if (endDeg - startDeg >= 359.9) {
            endDeg = startDeg + 359.99;
        }
        double a0 = Math.toRadians(startDeg);
        double a1 = Math.toRadians(endDeg);
        double x0o = cx + outerR * Math.cos(a0);
        double y0o = cy + outerR * Math.sin(a0);
        double x1o = cx + outerR * Math.cos(a1);
        double y1o = cy + outerR * Math.sin(a1);
        double x1i = cx + innerR * Math.cos(a1);
        double y1i = cy + innerR * Math.sin(a1);
        double x0i = cx + innerR * Math.cos(a0);
        double y0i = cy + innerR * Math.sin(a0);
        int large = (endDeg - startDeg) > 180 ? 1 : 0;
        return String.format(Locale.US,
                "<path d=\"M %.2f %.2f A %.2f %.2f 0 %d 1 %.2f %.2f L %.2f %.2f A %.2f %.2f 0 %d 0 %.2f %.2f Z\" fill=\"%s\"/>",
                x0o, y0o, outerR, outerR, large, x1o, y1o,
                x1i, y1i, innerR, innerR, large, x0i, y0i,
                color);
    }

    private static String svgFrame(String inner) {
        return String.format(
                "<svg class=\"chart-svg\" viewBox=\"0 0 %d %d\" xmlns=\"http://www.w3.org/2000/svg\" role=\"img\">%s</svg>",
                CHART_W, CHART_H, inner);
    }

    private static String emptyChart(String message) {
        return svgFrame(String.format(
                "<text x=\"%d\" y=\"%d\" text-anchor=\"middle\" class=\"axis-label\">%s</text>",
                CHART_W / 2, CHART_H / 2, escapeXml(message)));
    }

    private static String escapeXml(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}

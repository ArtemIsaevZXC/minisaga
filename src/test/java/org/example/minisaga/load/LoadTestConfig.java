package org.example.minisaga.load;

/**
 * Параметры нагрузочного прогона (system properties или значения по умолчанию).
 */
public record LoadTestConfig(
        int totalRequests,
        int concurrency,
        double failureRatio,
        int stepDelayMs,
        String reportDir
) {

    private static final String PROP_REQUESTS = "load.requests";
    private static final String PROP_CONCURRENCY = "load.concurrency";
    private static final String PROP_FAILURE_RATIO = "load.failureRatio";
    private static final String PROP_STEP_DELAY_MS = "load.stepDelayMs";
    private static final String PROP_REPORT_DIR = "load.reportDir";

    /** Значения по умолчанию — репрезентативный прогон для демонстрации. */
    public static final int DEFAULT_REQUESTS = 500;
    public static final int DEFAULT_CONCURRENCY = 25;
    public static final double DEFAULT_FAILURE_RATIO = 0.25;

    public static LoadTestConfig fromSystemProperties() {
        return new LoadTestConfig(
                Integer.getInteger(PROP_REQUESTS, DEFAULT_REQUESTS),
                Integer.getInteger(PROP_CONCURRENCY, DEFAULT_CONCURRENCY),
                Double.parseDouble(System.getProperty(PROP_FAILURE_RATIO, String.valueOf(DEFAULT_FAILURE_RATIO))),
                Integer.getInteger(PROP_STEP_DELAY_MS, 0),
                System.getProperty(PROP_REPORT_DIR, "target/saga-load-report")
        );
    }
}

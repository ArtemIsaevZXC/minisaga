package org.example.minisaga.load;

/**
 * Результат одного HTTP-вызова POST /api/saga/execute.
 */
public record LoadTestSample(
        String sagaId,
        String scenario,
        int httpStatus,
        boolean sagaSuccess,
        long latencyMs,
        /** Момент завершения HTTP-запроса относительно старта прогона, мс. */
        long completedOffsetMs,
        String message
) {
}

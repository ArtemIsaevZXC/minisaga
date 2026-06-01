package org.example.minisaga.exception;

import lombok.Getter;

/**
 * Участник Saga вернул HTTP-статус вне диапазона 2xx.
 * <p>
 * Оркестратор трактует это как сбой шага и запускает компенсацию.
 */
@Getter
public class ParticipantHttpException extends RuntimeException {

    /** HTTP-код ответа участника. */
    private final int httpStatus;

    /** Тело ответа участника (если есть). */
    private final String responseBody;

    /**
     * @param httpStatus   код статуса (4xx или 5xx)
     * @param responseBody тело ответа
     */
    public ParticipantHttpException(int httpStatus, String responseBody) {
        super("Участник вернул HTTP " + httpStatus + ": " + abbreviate(responseBody));
        this.httpStatus = httpStatus;
        this.responseBody = responseBody;
    }

    private static String abbreviate(String body) {
        if (body == null || body.isBlank()) {
            return "(пустое тело)";
        }
        return body.length() > 500 ? body.substring(0, 500) + "…" : body;
    }
}

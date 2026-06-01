package org.example.minisaga.model;

import lombok.Builder;
import lombok.Value;

import java.time.Instant;

/**
 * Неизменяемая запись журнала выполнения одного шага саги.
 */
@Value
@Builder
public class StepLogEntry {

    /** Идентификатор шага, к которому относится запись. */
    String stepId;

    /** Признак успешного завершения последней попытки вызова action. */
    boolean success;

    /** Тело ответа участника или текст ошибки. */
    String message;

    /** HTTP-статус ответа участника; {@code 0} при сетевой ошибке до ответа. */
    int httpStatus;

    /** Номер попытки, зафиксированной в журнале (1..maxAttempts). */
    int attempt;

    /** Момент фиксации записи в журнале (UTC). */
    @Builder.Default
    Instant timestamp = Instant.now();
}

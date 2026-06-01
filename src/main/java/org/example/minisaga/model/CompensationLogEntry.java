package org.example.minisaga.model;

import lombok.Builder;
import lombok.Value;

import java.time.Instant;

/**
 * Неизменяемая запись журнала компенсации одного выполненного шага.
 */
@Value
@Builder
public class CompensationLogEntry {

    /** Идентификатор компенсируемого шага. */
    String stepId;

    /** Признак успешного вызова compensation после всех повторов. */
    boolean success;

    /** Тело ответа участника или текст ошибки. */
    String message;

    /** HTTP-статус ответа участника; {@code 0} при сетевой ошибке до ответа. */
    int httpStatus;

    /** Число использованных попыток компенсации. */
    int attempt;

    /** Момент фиксации записи в журнале (UTC). */
    @Builder.Default
    Instant timestamp = Instant.now();
}

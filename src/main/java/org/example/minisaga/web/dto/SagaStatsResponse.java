package org.example.minisaga.web.dto;

import lombok.Builder;
import lombok.Value;

/**
 * Ответ {@code GET /api/saga/stats} — агрегированная статистика оркестратора.
 */
@Value
@Builder
public class SagaStatsResponse {

    /** Всего принято запросов на выполнение саг. */
    long totalSubmitted;

    /** Завершено саг (успешно + с ошибкой). */
    long totalFinished;

    /** Число саг в очереди ожидания свободного воркера. */
    int queued;

    /** Число саг, выполняемых воркерами прямо сейчас. */
    int active;

    /** Успешно завершённые саги. */
    long completed;

    /** Саги, завершившиеся ошибкой шага. */
    long failed;

    /** Записей в in-memory хранилище (все статусы). */
    int stored;
}

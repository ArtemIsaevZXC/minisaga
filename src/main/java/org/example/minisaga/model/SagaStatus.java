package org.example.minisaga.model;

/**
 * Жизненный цикл одной саги в in-memory хранилище.
 * <p>
 * Переходы: {@link #PENDING} → {@link #EXECUTING} → {@link #COMPLETED} |
 * {@link #FAILED} → {@link #COMPENSATING} → {@link #COMPENSATED}.
 */
public enum SagaStatus {

    /** Сага принята и ожидает свободного воркера из пула. */
    PENDING,

    /** Выполняются прямые действия шагов (action) последовательно. */
    EXECUTING,

    /** Все шаги выполнены успешно, компенсация не требуется. */
    COMPLETED,

    /** Один из шагов завершился ошибкой; запущена или будет запущена компенсация. */
    FAILED,

    /** Выполняются компенсирующие вызовы (compensation) в обратном порядке. */
    COMPENSATING,

    /**
     * Компенсации завершены (успешно или с ошибками — детали в {@link SagaState#getCompensationLog()}).
     */
    COMPENSATED;

    /**
     * @return {@code true}, если сага больше не выполняется (успех или компенсация завершены)
     */
    public boolean isFinal() {
        return this == COMPLETED || this == COMPENSATED;
    }
}

package org.example.minisaga.exception;

import lombok.Getter;

/**
 * Исключение при обращении к несуществующей саге в хранилище.
 * <p>
 * Преобразуется в HTTP {@code 404 Not Found}.
 */
@Getter
public class SagaNotFoundException extends RuntimeException {

    /** Идентификатор саги, которая не найдена. */
    private final String sagaId;

    /**
     * @param sagaId идентификатор отсутствующей саги
     */
    public SagaNotFoundException(String sagaId) {
        super("Сага не найдена: " + sagaId);
        this.sagaId = sagaId;
    }
}

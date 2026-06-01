package org.example.minisaga.config;

/**
 * Политика удаления завершённых саг из in-memory хранилища.
 */
public enum SagaRetentionPolicy {

    /** Удалить запись сразу при переходе в {@link org.example.minisaga.model.SagaStatus#COMPLETED} или {@link org.example.minisaga.model.SagaStatus#COMPENSATED}. */
    IMMEDIATE,

    /** Хранить до истечения {@code saga.storage.ttl-after-final}, затем удалять шедулером. */
    TTL
}

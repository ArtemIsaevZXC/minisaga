package org.example.minisaga.exception;

/**
 * Исключение переполнения очереди ожидающих саг.
 * <p>
 * Преобразуется контроллером в HTTP {@code 429 Too Many Requests}.
 */
public class QueueFullException extends RuntimeException {

    /**
     * Создаёт исключение с сообщением по умолчанию.
     */
    public QueueFullException() {
        super("Очередь саг переполнена, повторите позже");
    }
}

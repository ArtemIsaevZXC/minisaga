package org.example.minisaga.service;

/**
 * Результат HTTP-вызова участника Saga после проверки статуса.
 *
 * @param httpStatus   код ответа (только 2xx для успешного шага)
 * @param body         тело ответа
 */
public record StepHttpResult(int httpStatus, String body) {
}

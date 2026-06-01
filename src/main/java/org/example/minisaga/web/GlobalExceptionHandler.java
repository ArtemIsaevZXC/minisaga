package org.example.minisaga.web;

import org.example.minisaga.exception.SagaNotFoundException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;

/**
 * Глобальная обработка типовых ошибок REST API оркестратора.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    /**
     * Сага с указанным идентификатором отсутствует в хранилище.
     *
     * @param ex исключение с {@code sagaId}
     * @return тело {@code {"error":"..."}} и статус 404
     */
    @ExceptionHandler(SagaNotFoundException.class)
    public ResponseEntity<Map<String, String>> notFound(SagaNotFoundException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", ex.getMessage()));
    }

    /**
     * Ошибка валидации тела запроса ({@code @Valid}).
     *
     * @param ex исключение Spring Validation
     * @return первое сообщение об ошибке поля и статус 400
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, String>> validation(MethodArgumentNotValidException ex) {
        String msg = ex.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(e -> e.getField() + ": " + e.getDefaultMessage())
                .orElse("Validation error");
        return ResponseEntity.badRequest().body(Map.of("error", msg));
    }
}

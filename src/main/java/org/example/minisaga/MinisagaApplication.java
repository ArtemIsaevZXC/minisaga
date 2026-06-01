package org.example.minisaga;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Spring Boot-приложение in-memory оркестратора Saga.
 * <p>
 * Включает асинхронное выполнение компенсаций и шедулер очистки хранилища саг.
 */
@SpringBootApplication
@EnableAsync
@EnableScheduling
public class MinisagaApplication {

    /**
     * Запуск приложения.
     *
     * @param args аргументы командной строки Spring Boot
     */
    public static void main(String[] args) {
        SpringApplication.run(MinisagaApplication.class, args);
    }
}

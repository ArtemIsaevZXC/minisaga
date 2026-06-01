package org.example.minisaga.config;

import org.example.minisaga.model.SagaState;
import org.springframework.boot.autoconfigure.web.client.RestClientBuilderConfigurer;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.web.client.RestClient;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;

/**
 * Конфигурация бинов инфраструктуры: HTTP-клиент, хранилище саг, пул компенсаций.
 */
@Configuration
@EnableConfigurationProperties(SagaProperties.class)
public class AppConfig {

    /**
     * Базовый билдер {@link RestClient}; таймауты connect/read задаются в {@link org.example.minisaga.service.SagaStepExecutor}.
     *
     * @return билдер RestClient без предустановленных таймаутов
     */
    @Bean
    public RestClient.Builder restClientBuilder(RestClientBuilderConfigurer configurer) {
        return configurer.configure(RestClient.builder());
    }

    /**
     * In-memory хранилище состояний всех саг (ключ — {@code sagaId}).
     *
     * @return потокобезопасная карта состояний
     */
    @Bean
    public ConcurrentHashMap<String, SagaState> sagaStore() {
        return new ConcurrentHashMap<>();
    }

    /**
     * Пул потоков для {@link org.springframework.scheduling.annotation.Async}-компенсаций.
     *
     * @return исполнитель с префиксом имён потоков {@code compensation-}
     */
    @Bean(name = "compensationExecutor")
    public Executor compensationExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(4);
        executor.setMaxPoolSize(8);
        executor.setQueueCapacity(50);
        executor.setThreadNamePrefix("compensation-");
        executor.initialize();
        return executor;
    }
}

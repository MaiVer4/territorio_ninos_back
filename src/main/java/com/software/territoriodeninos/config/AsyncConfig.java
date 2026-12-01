package com.software.territoriodeninos.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.aop.interceptor.AsyncUncaughtExceptionHandler;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.AsyncConfigurer;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;

/**
 * Pool acotado para tareas @Async (envío de correos) que evita crear hilos ilimitados
 * y registra excepciones no capturadas.
 */
@Slf4j
@Configuration
public class AsyncConfig implements AsyncConfigurer {

    @Override
    public Executor getAsyncExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(200);
        executor.setThreadNamePrefix("tdn-async-");
        executor.setRejectedExecutionHandler((r, exec) ->
                log.error("Cola de tareas asíncronas llena ({} elementos); tarea {} descartada sin bloquear hilo HTTP.",
                        exec.getQueue().size(), r.getClass().getSimpleName()));
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(20);
        executor.initialize();
        return executor;
    }

    @Override
    public AsyncUncaughtExceptionHandler getAsyncUncaughtExceptionHandler() {
        return (ex, method, params) -> log.error("Error en tarea asíncrona {}: {}", method.getName(), ex.getMessage(), ex);
    }
}

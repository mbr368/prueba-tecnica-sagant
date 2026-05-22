package com.hub.notification.infrastructure.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.scheduling.TaskScheduler;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;

@Configuration
@EnableAsync
public class AsyncConfig {

    @Bean(name = "notificationTaskExecutor")
    @Primary
    public Executor notificationTaskExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor() {
            @Override
            protected BlockingQueue<Runnable> createQueue(int queueCapacity) {
                // Forzamos el uso de una PriorityBlockingQueue nativa en lugar de la LinkedBlockingQueue por defecto.
                return new PriorityBlockingQueue<>(queueCapacity);
            }
        };

        executor.setCorePoolSize(10);
        executor.setMaxPoolSize(50);
        executor.setQueueCapacity(10000);
        executor.setThreadNamePrefix("notif-worker-");
        executor.setTaskDecorator(new MdcTaskDecorator());
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.initialize();
        return executor;
    }

    @Bean(name = "notificationTaskScheduler")
    public TaskScheduler notificationTaskScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolSchedulerWithMdc();
        scheduler.setPoolSize(5);
        scheduler.setThreadNamePrefix("notif-retry-");
        scheduler.initialize();
        return scheduler;
    }

    /**
     * Extensión de ThreadPoolTaskScheduler para asegurar la correcta propagación de MDC en tareas programadas.
     */
    private static class ThreadPoolSchedulerWithMdc extends ThreadPoolTaskScheduler {
        private final MdcTaskDecorator decorator = new MdcTaskDecorator();

        @Override
        public void execute(Runnable task) {
            super.execute(decorator.decorate(task));
        }
    }
}

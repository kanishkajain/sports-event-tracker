package com.sporty.eventtracker.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

@Configuration
public class SchedulerConfig {

    /**
     * Single shared scheduler used by {@code EventLifecycleService} to run
     * per-event polling tasks. Sized from config (default 10 threads).
     * <p>
     * Graceful shutdown is enabled so when the JVM stops, the scheduler waits
     * for in-flight tasks to settle (bounded by awaitTerminationSeconds).
     */
    @Bean(destroyMethod = "shutdown")
    public TaskScheduler taskScheduler(AppProperties props) {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(props.scheduler().poolSize());
        scheduler.setThreadNamePrefix("event-poll-");
        scheduler.setWaitForTasksToCompleteOnShutdown(true);
        scheduler.setAwaitTerminationSeconds(15);
        scheduler.setRemoveOnCancelPolicy(true);
        scheduler.initialize();
        return scheduler;
    }
}

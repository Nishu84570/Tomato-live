package Tomato_live.dispatch;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

@Configuration
public class DispatchSchedulingConfiguration {

    private static final int SCHEDULER_POOL_SIZE = 4;

    private static final int SHUTDOWN_WAIT_SECONDS = 10;

    // ==========================================
    // SHARED MULTI-THREAD TASK SCHEDULER
    // ==========================================

    @Bean(name = "taskScheduler")
    public ThreadPoolTaskScheduler taskScheduler() {

        ThreadPoolTaskScheduler scheduler =
                new ThreadPoolTaskScheduler();

        scheduler.setPoolSize(
                SCHEDULER_POOL_SIZE
        );

        scheduler.setThreadNamePrefix(
                "tomato-scheduler-"
        );

        scheduler.setRemoveOnCancelPolicy(
                true
        );

        scheduler.setWaitForTasksToCompleteOnShutdown(
                true
        );

        scheduler.setAwaitTerminationSeconds(
                SHUTDOWN_WAIT_SECONDS
        );

        return scheduler;
    }
}
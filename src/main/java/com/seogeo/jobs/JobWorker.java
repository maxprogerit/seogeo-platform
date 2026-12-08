package com.seogeo.jobs;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Polls the queue and runs each job on a virtual thread, bounded by max-concurrency. */
@Component
@ConditionalOnProperty(value = "app.jobs.enabled", havingValue = "true")
public class JobWorker {

    private static final Logger log = LoggerFactory.getLogger(JobWorker.class);

    private final JobQueue queue;
    private final JobProperties props;
    private final Map<String, JobHandler> handlers;
    private final Semaphore permits;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private final String workerId = "worker-" + UUID.randomUUID().toString().substring(0, 8);

    public JobWorker(JobQueue queue, JobProperties props, List<JobHandler> handlers) {
        this.queue = queue;
        this.props = props;
        this.handlers = handlers.stream().collect(Collectors.toMap(JobHandler::type, Function.identity()));
        this.permits = new Semaphore(props.maxConcurrency());
    }

    @Scheduled(fixedDelayString = "${app.jobs.poll-interval-ms}")
    public void poll() {
        int free = Math.min(props.batchSize(), permits.availablePermits());
        for (ClaimedJob job : queue.claim(free, workerId)) {
            permits.acquireUninterruptibly();
            executor.submit(() -> {
                try {
                    run(job);
                } finally {
                    permits.release();
                }
            });
        }
    }

    @Scheduled(fixedDelay = 60_000)
    public void reapStale() {
        int released = queue.releaseStale(props.staleAfter());
        if (released > 0) {
            log.warn("Released {} stale jobs back to the queue", released);
        }
    }

    private void run(ClaimedJob job) {
        JobHandler handler = handlers.get(job.type());
        if (handler == null) {
            queue.markFailed(new ClaimedJob(job.id(), job.type(), job.tenantId(), job.payload(),
                    job.maxAttempts(), job.maxAttempts()), "No handler for job type " + job.type());
            return;
        }
        try {
            handler.handle(job);
            queue.markDone(job.id());
        } catch (PermanentJobFailure e) {
            log.warn("Job {} ({}) failed permanently: {}", job.id(), job.type(), e.getMessage());
            queue.markFailed(new ClaimedJob(job.id(), job.type(), job.tenantId(), job.payload(),
                    job.maxAttempts(), job.maxAttempts()), e.getMessage());
        } catch (Exception e) {
            log.warn("Job {} ({}) attempt {}/{} failed: {}", job.id(), job.type(),
                    job.attempts(), job.maxAttempts(), e.toString());
            queue.markFailed(job, e.toString());
        }
    }

    @PreDestroy
    void shutdown() {
        executor.shutdown();
    }
}

package com.seogeo.jobs;

/**
 * One implementation per job type. Handlers must be safe to re-run:
 * a job can be retried after a crash or a failed attempt.
 */
public interface JobHandler {

    String type();

    void handle(ClaimedJob job) throws Exception;
}

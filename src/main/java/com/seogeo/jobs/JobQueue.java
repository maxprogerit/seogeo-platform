package com.seogeo.jobs;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Durable job queue on a plain Postgres table.
 * Workers claim rows with FOR UPDATE SKIP LOCKED, so several app instances
 * can poll the same table without double-processing a job.
 */
@Component
public class JobQueue {

    private static final Duration BASE_BACKOFF = Duration.ofSeconds(30);

    private final JdbcTemplate jdbc;
    private final JsonMapper json;

    public JobQueue(JdbcTemplate jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    /** Joins the caller's transaction: the job exists only if the business change commits. */
    public long enqueue(String type, UUID tenantId, Map<String, ?> payload) {
        return jdbc.queryForObject(
                "INSERT INTO jobs (type, tenant_id, payload) VALUES (?, ?, ?::jsonb) RETURNING id",
                Long.class, type, tenantId, json.writeValueAsString(payload));
    }

    public List<ClaimedJob> claim(int limit, String workerId) {
        if (limit <= 0) {
            return List.of();
        }
        return jdbc.query("""
                UPDATE jobs
                   SET status = 'RUNNING', locked_at = now(), locked_by = ?,
                       attempts = attempts + 1, updated_at = now()
                 WHERE id IN (SELECT id FROM jobs
                               WHERE status = 'PENDING' AND run_at <= now()
                               ORDER BY run_at
                               LIMIT ?
                               FOR UPDATE SKIP LOCKED)
                RETURNING id, type, tenant_id, payload::text AS payload, attempts, max_attempts
                """,
                (rs, i) -> new ClaimedJob(rs.getLong("id"), rs.getString("type"),
                        rs.getObject("tenant_id", UUID.class), rs.getString("payload"),
                        rs.getInt("attempts"), rs.getInt("max_attempts")),
                workerId, limit);
    }

    public void markDone(long jobId) {
        jdbc.update("UPDATE jobs SET status = 'DONE', locked_at = NULL, updated_at = now() WHERE id = ?", jobId);
    }

    /** Retries with exponential backoff (30s, 60s, 120s...) until max_attempts, then FAILED. */
    public void markFailed(ClaimedJob job, String error) {
        if (job.isLastAttempt()) {
            jdbc.update("""
                    UPDATE jobs SET status = 'FAILED', last_error = ?, locked_at = NULL, updated_at = now()
                     WHERE id = ?""", truncate(error), job.id());
        } else {
            long delaySeconds = BASE_BACKOFF.getSeconds() << (job.attempts() - 1);
            jdbc.update("""
                    UPDATE jobs SET status = 'PENDING', last_error = ?, locked_at = NULL,
                           run_at = now() + make_interval(secs => ?), updated_at = now()
                     WHERE id = ?""", truncate(error), delaySeconds, job.id());
        }
    }

    /** Heartbeat for long jobs, so the stale-job reaper does not hand them to another worker. */
    public void touch(long jobId) {
        jdbc.update("UPDATE jobs SET locked_at = now(), updated_at = now() WHERE id = ? AND status = 'RUNNING'", jobId);
    }

    /** Returns jobs from crashed workers back to the queue. */
    public int releaseStale(Duration staleAfter) {
        return jdbc.update("""
                UPDATE jobs SET status = 'PENDING', locked_at = NULL, locked_by = NULL, updated_at = now()
                 WHERE status = 'RUNNING' AND locked_at < now() - make_interval(secs => ?)""",
                staleAfter.toSeconds());
    }

    public <T> T readPayload(ClaimedJob job, Class<T> type) {
        return json.readValue(job.payload(), type);
    }

    private static String truncate(String s) {
        if (s == null) {
            return null;
        }
        return s.length() > 4000 ? s.substring(0, 4000) : s;
    }
}

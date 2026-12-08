package com.seogeo.jobs;

/** Thrown by a handler when retrying cannot help (bad input, budget exhausted, model refusal). */
public class PermanentJobFailure extends RuntimeException {
    public PermanentJobFailure(String message, Throwable cause) {
        super(message, cause);
    }
}

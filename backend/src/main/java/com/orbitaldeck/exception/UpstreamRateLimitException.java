package com.orbitaldeck.exception;

public class UpstreamRateLimitException extends RuntimeException {

    private final long retryAfterSeconds;

    public UpstreamRateLimitException(String message, long retryAfterSeconds) {
        super(message);
        this.retryAfterSeconds = retryAfterSeconds > 0 ? retryAfterSeconds : 60L;
    }

    public long getRetryAfterSeconds() {
        return retryAfterSeconds;
    }
}

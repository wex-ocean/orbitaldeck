package com.orbitaldeck.exception;

public class AuthRateLimitException extends RuntimeException {

    private final long retryAfterSeconds;

    public AuthRateLimitException(long retryAfterSeconds) {
        super("Too many authentication attempts. Try again in " + retryAfterSeconds + "s.");
        this.retryAfterSeconds = Math.max(1L, retryAfterSeconds);
    }

    public long getRetryAfterSeconds() {
        return retryAfterSeconds;
    }
}

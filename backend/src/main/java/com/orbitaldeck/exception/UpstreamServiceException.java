package com.orbitaldeck.exception;

import org.springframework.http.HttpStatusCode;

public class UpstreamServiceException extends RuntimeException {

    private final HttpStatusCode upstreamStatus;

    public UpstreamServiceException(String message, HttpStatusCode upstreamStatus) {
        super(message);
        this.upstreamStatus = upstreamStatus;
    }

    public UpstreamServiceException(String message, Throwable cause) {
        super(message, cause);
        this.upstreamStatus = null;
    }

    public HttpStatusCode getUpstreamStatus() {
        return upstreamStatus;
    }
}

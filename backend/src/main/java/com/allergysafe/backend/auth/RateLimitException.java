package com.allergysafe.backend.auth;

/**
 * Exception thrown when authentication rate limits are exceeded.
 * Mapped to HTTP 429 Too Many Requests by ApiExceptionHandler.
 */
public class RateLimitException extends RuntimeException {
  public RateLimitException(String message) {
    super(message);
  }
}

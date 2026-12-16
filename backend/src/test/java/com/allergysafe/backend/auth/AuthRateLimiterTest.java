package com.allergysafe.backend.auth;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class AuthRateLimiterTest {

  @Test
  void allowsUpToTwelveAttemptsWithinWindow() {
    AuthRateLimiter limiter = new AuthRateLimiter();
    for (int i = 0; i < 12; i++) {
      assertDoesNotThrow(() -> limiter.check("login:127.0.0.1"));
    }
  }

  @Test
  void throwsRateLimitExceptionOnThirteenthAttempt() {
    AuthRateLimiter limiter = new AuthRateLimiter();
    for (int i = 0; i < 12; i++) {
      limiter.check("login:10.0.0.1");
    }
    assertThrows(RateLimitException.class, () -> limiter.check("login:10.0.0.1"));
  }

  @Test
  void isolatesRateLimitBucketsPerKey() {
    AuthRateLimiter limiter = new AuthRateLimiter();
    for (int i = 0; i < 12; i++) {
      limiter.check("login:user-a");
    }
    assertThrows(RateLimitException.class, () -> limiter.check("login:user-a"));
    assertDoesNotThrow(() -> limiter.check("login:user-b"));
  }
}

package com.allergysafe.backend.auth;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class AuthRateLimiterTest {

  private static final class MutableClock extends Clock {
    private final AtomicLong epochMillis;

    private MutableClock(long initialMillis) {
      this.epochMillis = new AtomicLong(initialMillis);
    }

    void advanceSeconds(long seconds) {
      epochMillis.addAndGet(seconds * 1000L);
    }

    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return this;
    }

    @Override
    public Instant instant() {
      return Instant.ofEpochMilli(epochMillis.get());
    }
  }

  @Test
  void allowsUpToTwelveAttemptsWithinWindow() {
    MutableClock clock = new MutableClock(1_000_000L);
    AuthRateLimiter limiter = new AuthRateLimiter(clock);
    for (int i = 0; i < 12; i++) {
      assertDoesNotThrow(() -> limiter.check("login:127.0.0.1"));
    }
  }

  @Test
  void enforcesTrueSlidingWindowAcrossBoundaries() {
    MutableClock clock = new MutableClock(1_000_000L);
    AuthRateLimiter limiter = new AuthRateLimiter(clock);

    for (int i = 0; i < 6; i++) {
      limiter.check("login:10.0.0.1");
    }
    clock.advanceSeconds(30);
    for (int i = 0; i < 6; i++) {
      limiter.check("login:10.0.0.1");
    }

    // 13th attempt within 60s must fail
    assertThrows(RateLimitException.class, () -> limiter.check("login:10.0.0.1"));

    // Advancing 30s (t=60s) expires only the first 6 attempts; 6 more succeed, 7th fails
    clock.advanceSeconds(30);
    for (int i = 0; i < 6; i++) {
      assertDoesNotThrow(() -> limiter.check("login:10.0.0.1"));
    }
    assertThrows(RateLimitException.class, () -> limiter.check("login:10.0.0.1"));

    // After full window passes, cleanup evicts stale bucket cleanly
    clock.advanceSeconds(61);
    limiter.cleanup();
    assertDoesNotThrow(() -> limiter.check("login:10.0.0.1"));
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

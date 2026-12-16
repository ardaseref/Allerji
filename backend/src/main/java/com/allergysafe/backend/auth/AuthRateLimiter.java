package com.allergysafe.backend.auth;

import java.time.Clock;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class AuthRateLimiter {
  private static final int MAX_ATTEMPTS = 12;
  private static final long WINDOW_MILLIS = 60_000L;

  private final Clock clock;
  private final Map<String, Deque<Long>> buckets = new ConcurrentHashMap<>();

  public AuthRateLimiter() {
    this(Clock.systemUTC());
  }

  AuthRateLimiter(Clock clock) {
    this.clock = clock;
  }

  public void check(String key) {
    long nowMs = clock.millis();
    buckets.compute(
        key,
        (ignored, existing) -> {
          Deque<Long> timestamps =
              (existing != null) ? existing : new ArrayDeque<>(MAX_ATTEMPTS);
          evictExpired(timestamps, nowMs);
          if (timestamps.size() >= MAX_ATTEMPTS) {
            throw new RateLimitException("Too many authentication attempts. Please wait a minute.");
          }
          timestamps.addLast(nowMs);
          return timestamps;
        });
  }

  /**
   * Periodically evict stale rate-limit buckets to prevent unbounded memory growth.
   * Runs every 2 minutes.
   */
  @Scheduled(fixedRate = 120_000)
  public void cleanup() {
    long nowMs = clock.millis();
    for (String key : buckets.keySet()) {
      buckets.computeIfPresent(
          key,
          (ignored, timestamps) -> {
            evictExpired(timestamps, nowMs);
            return timestamps.isEmpty() ? null : timestamps;
          });
    }
  }

  private static void evictExpired(Deque<Long> timestamps, long nowMs) {
    while (!timestamps.isEmpty() && nowMs - timestamps.peekFirst() >= WINDOW_MILLIS) {
      timestamps.pollFirst();
    }
  }
}

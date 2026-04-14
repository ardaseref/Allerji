package com.allergysafe.backend.auth;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class AuthRateLimiter {
  private static final int MAX_ATTEMPTS = 12;
  private static final long WINDOW_SECONDS = 60;
  private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();

  public void check(String key) {
    long now = Instant.now().getEpochSecond();
    Bucket bucket = buckets.computeIfAbsent(key, ignored -> new Bucket(now, 0));
    synchronized (bucket) {
      if (now - bucket.windowStart > WINDOW_SECONDS) {
        bucket.windowStart = now;
        bucket.count = 0;
      }
      bucket.count++;
      if (bucket.count > MAX_ATTEMPTS) {
        throw new RateLimitException("Too many authentication attempts. Please wait a minute.");
      }
    }
  }

  /**
   * Periodically evict stale rate-limit buckets to prevent unbounded memory growth.
   * Runs every 2 minutes.
   */
  @Scheduled(fixedRate = 120_000)
  public void cleanup() {
    long now = Instant.now().getEpochSecond();
    buckets.entrySet().removeIf(e -> now - e.getValue().windowStart > WINDOW_SECONDS * 2);
  }

  private static final class Bucket {
    long windowStart;
    int count;

    private Bucket(long windowStart, int count) {
      this.windowStart = windowStart;
      this.count = count;
    }
  }
}

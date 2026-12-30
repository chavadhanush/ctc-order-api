package com.dhanush.orders.ratelimit;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * Allows a fixed number of requests per time window, then refuses until the
 * window ends. The count is kept in memory, so it is per running instance.
 */
public class FixedWindowRateLimiter {

    /** retryAfterSeconds is 0 when the request is allowed. */
    public record Decision(boolean allowed, int remaining, long retryAfterSeconds) {
    }

    private final int limit;
    private final Duration window;
    private final Clock clock;

    private Instant windowEnd = Instant.MIN;
    private int used;

    public FixedWindowRateLimiter(int limit, Duration window, Clock clock) {
        if (limit < 1 || window.isZero() || window.isNegative()) {
            throw new IllegalArgumentException("The limit and the window must be positive");
        }
        this.limit = limit;
        this.window = window;
        this.clock = clock;
    }

    /** Synchronized so two requests can never both take the last free place. */
    public synchronized Decision tryAcquire() {
        Instant now = clock.instant();
        if (!now.isBefore(windowEnd)) {
            windowEnd = now.plus(window);
            used = 0;
        }
        if (used >= limit) {
            long millis = Duration.between(now, windowEnd).toMillis();
            return new Decision(false, 0, Math.max(1, (millis + 999) / 1000));
        }
        used++;
        return new Decision(true, limit - used, 0);
    }
}

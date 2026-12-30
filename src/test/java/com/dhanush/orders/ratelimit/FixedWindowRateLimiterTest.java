package com.dhanush.orders.ratelimit;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FixedWindowRateLimiterTest {

    /** A clock the test moves by hand, so no test has to sleep. */
    private static final class TestClock extends Clock {
        private Instant now = Instant.parse("2026-01-01T00:00:00Z");

        void advance(Duration by) { now = now.plus(by); }

        @Override public Instant instant() { return now; }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
    }

    private final TestClock clock = new TestClock();
    private final FixedWindowRateLimiter limiter = new FixedWindowRateLimiter(2, Duration.ofSeconds(60), clock);

    @Test
    void refusesOnceTheLimitIsReachedAndSaysHowLongToWait() {
        assertThat(limiter.tryAcquire()).isEqualTo(new FixedWindowRateLimiter.Decision(true, 1, 0));
        assertThat(limiter.tryAcquire()).isEqualTo(new FixedWindowRateLimiter.Decision(true, 0, 0));
        clock.advance(Duration.ofMillis(20_500));
        assertThat(limiter.tryAcquire()).isEqualTo(new FixedWindowRateLimiter.Decision(false, 0, 40));
    }

    @Test
    void allowsRequestsAgainInTheNextWindow() {
        limiter.tryAcquire();
        limiter.tryAcquire();
        clock.advance(Duration.ofSeconds(59));
        assertThat(limiter.tryAcquire().allowed()).isFalse();
        clock.advance(Duration.ofSeconds(1));
        assertThat(limiter.tryAcquire().allowed()).isTrue();
    }

    @Test
    void neverAllowsMoreThanTheLimitWhenThreadsCompete() {
        var shared = new FixedWindowRateLimiter(100, Duration.ofSeconds(60), clock);
        var allowed = new AtomicInteger();
        IntStream.range(0, 5_000).parallel().forEach(i -> {
            if (shared.tryAcquire().allowed()) {
                allowed.incrementAndGet();
            }
        });
        assertThat(allowed).hasValue(100);
    }

    @Test
    void rejectsSettingsThatMakeNoSense() {
        assertThatThrownBy(() -> new FixedWindowRateLimiter(0, Duration.ofSeconds(1), clock))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new FixedWindowRateLimiter(1, Duration.ZERO, clock))
                .isInstanceOf(IllegalArgumentException.class);
    }
}

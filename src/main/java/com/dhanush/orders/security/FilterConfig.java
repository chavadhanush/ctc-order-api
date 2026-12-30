package com.dhanush.orders.security;

import com.dhanush.orders.common.ProblemWriter;
import com.dhanush.orders.ratelimit.FixedWindowRateLimiter;
import com.dhanush.orders.ratelimit.WriteRateLimitFilter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.Duration;

/** Both filters cover /api only, so the docs and the health check stay public. */
@Configuration
public class FilterConfig {

    private static final int MIN_KEY_LENGTH = 16;

    @Bean
    FilterRegistrationBean<ApiKeyFilter> apiKeyFilter(@Value("${orders.api-key}") String apiKey,
                                                      ProblemWriter problems) {
        if (apiKey.length() < MIN_KEY_LENGTH) {
            throw new IllegalStateException("API_KEY must have at least " + MIN_KEY_LENGTH + " characters");
        }
        return register(new ApiKeyFilter(apiKey, problems), 1);
    }

    @Bean
    FilterRegistrationBean<WriteRateLimitFilter> writeRateLimitFilter(
            @Value("${orders.rate-limit.max-writes}") int maxWrites,
            @Value("${orders.rate-limit.window}") Duration window,
            ProblemWriter problems) {
        var limiter = new FixedWindowRateLimiter(maxWrites, window, Clock.systemUTC());
        // After the key check, so strangers cannot use up the real client's limit.
        return register(new WriteRateLimitFilter(limiter, problems), 2);
    }

    private static <T extends jakarta.servlet.Filter> FilterRegistrationBean<T> register(T filter, int order) {
        var registration = new FilterRegistrationBean<>(filter);
        registration.addUrlPatterns("/api/*");
        registration.setOrder(order);
        return registration;
    }
}

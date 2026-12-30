package com.dhanush.orders.security;

import com.dhanush.orders.common.ProblemWriter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** Rejects any API request that does not carry the right X-API-Key header. */
public class ApiKeyFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-API-Key";

    private final byte[] expectedKey;
    private final ProblemWriter problems;

    public ApiKeyFilter(String apiKey, ProblemWriter problems) {
        this.expectedKey = apiKey.getBytes(StandardCharsets.UTF_8);
        this.problems = problems;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String key = request.getHeader(HEADER);
        // isEqual takes the same time wherever the keys differ, so the key
        // cannot be guessed character by character from response times.
        if (key == null || !MessageDigest.isEqual(expectedKey, key.getBytes(StandardCharsets.UTF_8))) {
            problems.write(request, response, HttpStatus.UNAUTHORIZED,
                    "Send a valid API key in the " + HEADER + " header");
            return;
        }
        chain.doFilter(request, response);
    }
}

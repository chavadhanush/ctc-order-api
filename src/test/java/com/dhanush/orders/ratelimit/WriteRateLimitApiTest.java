package com.dhanush.orders.ratelimit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "orders.rate-limit.max-writes=3")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class WriteRateLimitApiTest {

    private static final String CANCEL_UNKNOWN = "/api/orders/00000000-0000-0000-0000-000000000000/cancel";

    @Autowired MockMvc mvc;

    @Test
    void limitsWritesButNotReadsAndIgnoresStrangers() throws Exception {
        for (int i = 0; i < 5; i++) {
            mvc.perform(post(CANCEL_UNKNOWN)).andExpect(status().isUnauthorized());
        }
        for (int i = 0; i < 3; i++) {
            mvc.perform(post(CANCEL_UNKNOWN).header("X-API-Key", "test-api-key-12345"))
                    .andExpect(status().isNotFound());
        }
        var refused = mvc.perform(post(CANCEL_UNKNOWN).header("X-API-Key", "test-api-key-12345"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.status").value(429))
                .andReturn().getResponse();
        assertThat(Integer.parseInt(refused.getHeader("Retry-After"))).isBetween(1, 60);

        mvc.perform(get("/api/orders").header("X-API-Key", "test-api-key-12345")).andExpect(status().isOk());
    }
}

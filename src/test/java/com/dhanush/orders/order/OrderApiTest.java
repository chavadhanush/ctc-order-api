package com.dhanush.orders.order;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The whole API over HTTP, with a real database behind it. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OrderApiTest {

    private static final String KEY = "test-api-key-12345";
    private static final String ORDER = """
            {"customer": {"name": "Asha", "email": "asha@example.com"},
             "items": [{"product": "Silk scarf", "quantity": 2, "price": 499.50},
                       {"product": "Belt", "quantity": 1, "price": 1200}]}""";
    private static final String OTHER_ORDER = """
            {"customer": {"name": "Ravi", "email": "ravi@example.com"},
             "items": [{"product": "Jacket", "quantity": 1, "price": 3000}]}""";

    @Autowired MockMvc mvc;
    @Autowired OrderRepository orders;

    @BeforeEach
    void emptyDatabase() {
        orders.deleteAll();
    }

    private ResultActions send(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.header("X-API-Key", KEY).contentType(MediaType.APPLICATION_JSON));
    }

    private String createOrder() throws Exception {
        String body = send(post("/api/orders").content(ORDER)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private ResultActions setStatus(String id, String status) throws Exception {
        return send(patch("/api/orders/" + id + "/status").content("{\"status\": \"" + status + "\"}"));
    }

    // ---------- create, read, update, cancel ----------

    @Test
    void createsAnOrderAndReadsItBack() throws Exception {
        String id = createOrder();
        send(get("/api/orders/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("pending"))
                .andExpect(jsonPath("$.customer.email").value("asha@example.com"))
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.items[0].product").value("Silk scarf"))
                .andExpect(jsonPath("$.items[0].lineTotal").value(999.00))
                .andExpect(jsonPath("$.total").value(2199.00))
                .andExpect(jsonPath("$.createdAt").isNotEmpty())
                .andExpect(jsonPath("$.updatedAt").isNotEmpty());
    }

    @Test
    void creatingAnOrderSaysWhereItIs() throws Exception {
        var result = send(post("/api/orders").content(ORDER)).andExpect(status().isCreated()).andReturn();
        String id = JsonPath.read(result.getResponse().getContentAsString(), "$.id");
        assertThat(result.getResponse().getHeader("Location")).endsWith("/api/orders/" + id);
    }

    @Test
    void updatesAPendingOrder() throws Exception {
        String id = createOrder();
        send(put("/api/orders/" + id).content(OTHER_ORDER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(3000.00));
        send(get("/api/orders/" + id))
                .andExpect(jsonPath("$.customer.name").value("Ravi"))
                .andExpect(jsonPath("$.items", hasSize(1)));
    }

    @Test
    void aPaidOrderCannotBeEditedButCanBeShipped() throws Exception {
        String id = createOrder();
        setStatus(id, "paid").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("paid"));
        send(put("/api/orders/" + id).content(OTHER_ORDER))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Only a pending order can be edited; this one is paid"));
        setStatus(id, "shipped").andExpect(status().isOk());
    }

    @Test
    void cancelsAnOrderOnceAndNeverAfterShipping() throws Exception {
        String id = createOrder();
        send(post("/api/orders/" + id + "/cancel"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("cancelled"));
        send(post("/api/orders/" + id + "/cancel")).andExpect(status().isConflict());

        String shipped = createOrder();
        setStatus(shipped, "paid");
        setStatus(shipped, "shipped");
        send(post("/api/orders/" + shipped + "/cancel")).andExpect(status().isConflict());
    }

    @Test
    void listsOrdersNewestFirstInPagesAndByStatus() throws Exception {
        String first = createOrder();
        createOrder();
        String last = createOrder();
        setStatus(first, "paid");

        send(get("/api/orders?size=2"))
                .andExpect(jsonPath("$.orders", hasSize(2)))
                .andExpect(jsonPath("$.orders[0].id").value(last))
                .andExpect(jsonPath("$.totalOrders").value(3))
                .andExpect(jsonPath("$.totalPages").value(2));
        send(get("/api/orders?status=paid"))
                .andExpect(jsonPath("$.orders", hasSize(1)))
                .andExpect(jsonPath("$.orders[0].id").value(first));
    }

    // ---------- API key ----------

    @Test
    void refusesRequestsWithoutTheRightKey() throws Exception {
        mvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON).content(ORDER))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401));
        mvc.perform(get("/api/orders").header("X-API-Key", "wrong")).andExpect(status().isUnauthorized());
        assertThat(orders.count()).isZero();
    }

    @Test
    void theHealthCheckAndDocsArePublic() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/orders'].post").exists());
    }

    // ---------- validation and errors ----------

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            {"customer":{"name":"","email":"a@b.co"},"items":[{"product":"X","quantity":1,"price":1}]}    | customer.name
            {"customer":{"name":"A","email":"nope"},"items":[{"product":"X","quantity":1,"price":1}]}     | customer.email
            {"items":[{"product":"X","quantity":1,"price":1}]}                                            | customer
            {"customer":{"name":"A","email":"a@b.co"},"items":[]}                                         | items
            {"customer":{"name":"A","email":"a@b.co"},"items":[{"product":" ","quantity":1,"price":1}]}   | items[0].product
            {"customer":{"name":"A","email":"a@b.co"},"items":[{"product":"X","quantity":0,"price":1}]}   | items[0].quantity
            {"customer":{"name":"A","email":"a@b.co"},"items":[{"product":"X","quantity":1,"price":-1}]}  | items[0].price
            {"customer":{"name":"A","email":"a@b.co"},"items":[{"product":"X","quantity":1,"price":1.005}]} | items[0].price
            {"customer":{"name":"A","email":"a@b.co"},"items":[{"product":"X","quantity":1}]}             | items[0].price
            """)
    void namesTheFieldThatIsWrong(String body, String field) throws Exception {
        send(post("/api/orders").content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field", hasItem(field)));
        assertThat(orders.count()).isZero();
    }

    @Test
    void rejectsBodiesItCannotUnderstand() throws Exception {
        send(post("/api/orders").content("{bad json")).andExpect(status().isBadRequest());
        send(post("/api/orders")).andExpect(status().isBadRequest());
        // A client must not be able to choose the status or the total.
        send(post("/api/orders").content(ORDER.replaceFirst("\\{", "{\"status\": \"paid\", ")))
                .andExpect(status().isBadRequest());
        send(post("/api/orders").content(ORDER.replace("\"quantity\": 2", "\"quantity\": 1.5")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void answersWithTheRightErrorForBadUrlsAndValues() throws Exception {
        send(get("/api/orders/" + UUID.randomUUID())).andExpect(status().isNotFound());
        send(get("/api/orders/not-a-uuid")).andExpect(status().isBadRequest());
        send(get("/api/orders?status=lost")).andExpect(status().isBadRequest());
        send(get("/api/orders?size=101")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("size"));
        send(get("/api/orders?page=-1")).andExpect(status().isBadRequest());
        send(get("/api/nothing-here")).andExpect(status().isNotFound());

        String id = createOrder();
        setStatus(id, "lost").andExpect(status().isBadRequest());
        setStatus(id, "shipped").andExpect(status().isConflict());
    }

    // ---------- idempotency ----------

    @Test
    void theSameKeyAndBodyReturnTheFirstOrder() throws Exception {
        String key = UUID.randomUUID().toString();
        String first = send(post("/api/orders").header("Idempotency-Key", key).content(ORDER))
                .andExpect(status().isCreated())
                .andExpect(header().doesNotExist("Idempotency-Replayed"))
                .andReturn().getResponse().getContentAsString();
        // 499.5 and 499.50 are the same price, so this is still a retry.
        send(post("/api/orders").header("Idempotency-Key", key).content(ORDER.replace("499.50", "499.5")))
                .andExpect(status().isOk())
                .andExpect(header().string("Idempotency-Replayed", "true"))
                .andExpect(content().json(first));
        assertThat(orders.count()).isEqualTo(1);
    }

    @Test
    void theSameKeyWithADifferentBodyIsRefused() throws Exception {
        send(post("/api/orders").header("Idempotency-Key", "k1").content(ORDER)).andExpect(status().isCreated());
        send(post("/api/orders").header("Idempotency-Key", "k1").content(OTHER_ORDER))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.detail", endsWith("different request body")));
        assertThat(orders.count()).isEqualTo(1);
    }

    @Test
    void ordersWithoutAKeyAreAlwaysNew() throws Exception {
        assertThat(createOrder()).isNotEqualTo(createOrder());
        assertThat(orders.count()).isEqualTo(2);
    }

    @Test
    void anUnusableKeyIsRefused() throws Exception {
        send(post("/api/orders").header("Idempotency-Key", "has space").content(ORDER))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("Idempotency-Key"));
        send(post("/api/orders").header("Idempotency-Key", "x".repeat(101)).content(ORDER))
                .andExpect(status().isBadRequest());
    }

    @Test
    void manyRequestsWithOneKeyAtTheSameMomentCreateOneOrder() throws Exception {
        int clients = 8;
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(clients);
        try {
            Callable<String> request = () -> {
                start.await();
                var response = send(post("/api/orders").header("Idempotency-Key", "same").content(ORDER))
                        .andReturn().getResponse();
                return response.getStatus() + " " + JsonPath.read(response.getContentAsString(), "$.id");
            };
            var futures = IntStream.range(0, clients).mapToObj(i -> pool.submit(request)).toList();
            start.countDown();
            List<String> results = new ArrayList<>();
            for (var future : futures) {
                results.add(future.get());
            }
            assertThat(results.stream().filter(r -> r.startsWith("201 "))).hasSize(1);
            assertThat(results.stream().filter(r -> r.startsWith("200 "))).hasSize(clients - 1);
            assertThat(results.stream().map(r -> r.substring(4)).distinct()).hasSize(1);
            assertThat(orders.count()).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }
}

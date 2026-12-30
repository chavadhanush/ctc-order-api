package com.dhanush.orders.order;

import com.dhanush.orders.order.OrderDtos.OrderRequest;
import com.dhanush.orders.order.OrderDtos.OrderResponse;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

/**
 * Creates an order at most once per Idempotency-Key. If a client retries after
 * a timeout, it gets the first order back instead of a second one.
 *
 * <p>This class has no transaction of its own: after a failed insert the
 * transaction is over, so the lookup that follows needs a new one.
 */
@Component
public class IdempotentOrderCreator {

    public record Result(OrderResponse order, boolean replayed) {
    }

    private final OrderService orders;

    public IdempotentOrderCreator(OrderService orders) {
        this.orders = orders;
    }

    public Result create(OrderRequest request, String key) {
        if (key == null) {
            return new Result(orders.create(request, null, null), false);
        }
        String hash = hash(request);
        Optional<OrderResponse> existing = orders.findByIdempotencyKey(key, hash);
        if (existing.isPresent()) {
            return new Result(existing.get(), true);
        }
        try {
            return new Result(orders.create(request, key, hash), false);
        } catch (DataIntegrityViolationException e) {
            // Two requests with the same key arrived together and the other one
            // won: the unique constraint stopped this insert.
            return orders.findByIdempotencyKey(key, hash)
                    .map(order -> new Result(order, true))
                    .orElseThrow(() -> e);
        }
    }

    /** A fingerprint of the order, used to notice a key reused for something else. */
    private static String hash(OrderRequest request) {
        List<LineItem> items = request.toLineItems();
        String text = request.customer() + "|" + items;
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Every Java runtime has SHA-256", e);
        }
    }
}

package com.dhanush.orders.order;

import com.dhanush.orders.order.OrderDtos.OrderPage;
import com.dhanush.orders.order.OrderDtos.OrderRequest;
import com.dhanush.orders.order.OrderDtos.OrderResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

@Service
public class OrderService {

    private final OrderRepository orders;

    public OrderService(OrderRepository orders) {
        this.orders = orders;
    }

    @Transactional
    public OrderResponse create(OrderRequest request, String idempotencyKey, String requestHash) {
        Order order = new Order(request.customer().name(), request.customer().email(),
                request.toLineItems(), idempotencyKey, requestHash);
        // Flushed now so a duplicate idempotency key fails here, where the
        // caller can handle it.
        return OrderResponse.from(orders.saveAndFlush(order));
    }

    /** The order made earlier with this key, if any. */
    @Transactional(readOnly = true)
    public Optional<OrderResponse> findByIdempotencyKey(String key, String requestHash) {
        return orders.findByIdempotencyKey(key).map(order -> {
            if (!requestHash.equals(order.getRequestHash())) {
                throw new IdempotencyKeyReusedException();
            }
            return OrderResponse.from(order);
        });
    }

    @Transactional(readOnly = true)
    public OrderResponse get(UUID id) {
        return OrderResponse.from(find(id));
    }

    @Transactional(readOnly = true)
    public OrderPage list(OrderStatus status, int page, int size) {
        // The id breaks ties, so an order never appears on two pages.
        Pageable pageable = PageRequest.of(page, size, Sort.by("createdAt").descending().and(Sort.by("id")));
        Page<Order> result = status == null ? orders.findAll(pageable) : orders.findByStatus(status, pageable);
        return new OrderPage(result.map(OrderResponse::from).getContent(), page, size,
                result.getTotalElements(), result.getTotalPages());
    }

    @Transactional
    public OrderResponse update(UUID id, OrderRequest request) {
        Order order = find(id);
        order.updateDetails(request.customer().name(), request.customer().email(), request.toLineItems());
        return OrderResponse.from(order);
    }

    @Transactional
    public OrderResponse changeStatus(UUID id, OrderStatus status) {
        Order order = find(id);
        order.changeStatus(status);
        return OrderResponse.from(order);
    }

    private Order find(UUID id) {
        return orders.findById(id).orElseThrow(() -> new OrderNotFoundException(id));
    }
}

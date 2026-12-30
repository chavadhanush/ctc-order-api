package com.dhanush.orders.order;

import com.dhanush.orders.order.OrderDtos.OrderPage;
import com.dhanush.orders.order.OrderDtos.OrderRequest;
import com.dhanush.orders.order.OrderDtos.OrderResponse;
import com.dhanush.orders.order.OrderDtos.StatusRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.UUID;

@RestController
@RequestMapping("/api/orders")
@Tag(name = "Orders")
public class OrderController {

    private final OrderService orders;
    private final IdempotentOrderCreator creator;

    public OrderController(OrderService orders, IdempotentOrderCreator creator) {
        this.orders = orders;
        this.creator = creator;
    }

    @PostMapping
    @Operation(summary = "Create an order",
            description = "Returns 201 for a new order, or 200 with the original order when the "
                    + "Idempotency-Key was already used for the same body.")
    public ResponseEntity<OrderResponse> create(
            @Valid @RequestBody OrderRequest request,
            @RequestHeader(name = "Idempotency-Key", required = false)
            @Pattern(regexp = "[\\x21-\\x7E]{1,100}", message = "must be 1 to 100 characters without spaces")
            String idempotencyKey) {
        IdempotentOrderCreator.Result result = creator.create(request, idempotencyKey);
        if (result.replayed()) {
            return ResponseEntity.ok().header("Idempotency-Replayed", "true").body(result.order());
        }
        URI location = ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}")
                .buildAndExpand(result.order().id()).toUri();
        return ResponseEntity.created(location).body(result.order());
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get one order")
    public OrderResponse get(@PathVariable UUID id) {
        return orders.get(id);
    }

    @GetMapping
    @Operation(summary = "List orders, newest first")
    public OrderPage list(@RequestParam(required = false) OrderStatus status,
                          @RequestParam(defaultValue = "0") @Min(0) @Max(100_000) int page,
                          @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return orders.list(status, page, size);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Replace the customer and items of a pending order")
    public OrderResponse update(@PathVariable UUID id, @Valid @RequestBody OrderRequest request) {
        return orders.update(id, request);
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Move an order to its next status",
            description = "Allowed: pending to paid or cancelled, paid to shipped or cancelled.")
    public OrderResponse changeStatus(@PathVariable UUID id, @Valid @RequestBody StatusRequest request) {
        return orders.changeStatus(id, request.status());
    }

    @PostMapping("/{id}/cancel")
    @Operation(summary = "Cancel an order that has not shipped")
    public OrderResponse cancel(@PathVariable UUID id) {
        return orders.changeStatus(id, OrderStatus.CANCELLED);
    }
}

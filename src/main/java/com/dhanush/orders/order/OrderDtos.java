package com.dhanush.orders.order;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** What the API accepts and returns, kept apart from the database entity. */
public final class OrderDtos {

    private OrderDtos() {
    }

    public record CustomerDto(
            @NotBlank @Size(max = 100) String name,
            @NotBlank @Email @Size(max = 254) String email) {
    }

    public record LineItemRequest(
            @NotBlank @Size(max = 200) String product,
            @NotNull @Min(1) @Max(10_000) Integer quantity,
            @NotNull @DecimalMin("0.00") @Digits(integer = 8, fraction = 2) BigDecimal price) {

        LineItem toLineItem() {
            // Digits allows at most 2 decimals, so this never rounds; it only
            // makes 10 and 10.00 the same value.
            return new LineItem(product, quantity, price.setScale(2, RoundingMode.UNNECESSARY));
        }
    }

    public record OrderRequest(
            @NotNull @Valid CustomerDto customer,
            @NotEmpty @Size(max = 100) List<@NotNull @Valid LineItemRequest> items) {

        List<LineItem> toLineItems() {
            return items.stream().map(LineItemRequest::toLineItem).toList();
        }
    }

    public record StatusRequest(@NotNull OrderStatus status) {
    }

    public record LineItemResponse(String product, int quantity, BigDecimal price, BigDecimal lineTotal) {
    }

    public record OrderResponse(UUID id, CustomerDto customer, List<LineItemResponse> items,
                                OrderStatus status, BigDecimal total, Instant createdAt, Instant updatedAt) {

        static OrderResponse from(Order order) {
            return new OrderResponse(
                    order.getId(),
                    new CustomerDto(order.getCustomerName(), order.getCustomerEmail()),
                    order.getItems().stream()
                            .map(i -> new LineItemResponse(i.product(), i.quantity(), i.price(), i.lineTotal()))
                            .toList(),
                    order.getStatus(), order.getTotal(), order.getCreatedAt(), order.getUpdatedAt());
        }
    }

    public record OrderPage(List<OrderResponse> orders, int page, int size, long totalOrders, int totalPages) {
    }
}

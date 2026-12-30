package com.dhanush.orders.order;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * An order and the rules for changing it. The rules live here, not in the
 * service, so no code path can skip them.
 */
@Entity
@Table(name = "orders")
public class Order {

    @Id
    private UUID id;

    @Column(nullable = false, length = 100)
    private String customerName;

    @Column(nullable = false, length = 254)
    private String customerEmail;

    @ElementCollection
    @CollectionTable(name = "order_items", joinColumns = @JoinColumn(name = "order_id"))
    @OrderColumn(name = "line_no")
    private List<LineItem> items = new ArrayList<>();

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OrderStatus status;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal total;

    @Column(length = 100, updatable = false)
    private String idempotencyKey;

    @Column(length = 64, updatable = false)
    private String requestHash;

    /** Stops two people editing the same order from overwriting each other. */
    @Version
    private Long version;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    protected Order() {
    }

    public Order(String customerName, String customerEmail, List<LineItem> items,
                 String idempotencyKey, String requestHash) {
        this.id = UUID.randomUUID();
        this.status = OrderStatus.PENDING;
        this.idempotencyKey = idempotencyKey;
        this.requestHash = requestHash;
        this.createdAt = now();
        setDetails(customerName, customerEmail, items);
        this.updatedAt = createdAt;
    }

    /** Replaces the customer and items. Only allowed before the order is paid. */
    public void updateDetails(String customerName, String customerEmail, List<LineItem> items) {
        if (status != OrderStatus.PENDING) {
            throw new InvalidOrderStateException(
                    "Only a pending order can be edited; this one is " + status.toJson());
        }
        setDetails(customerName, customerEmail, items);
        this.updatedAt = now();
    }

    public void changeStatus(OrderStatus next) {
        if (!status.canChangeTo(next)) {
            throw new InvalidOrderStateException(
                    "An order cannot go from " + status.toJson() + " to " + next.toJson());
        }
        this.status = next;
        this.updatedAt = now();
    }

    private void setDetails(String customerName, String customerEmail, List<LineItem> items) {
        this.customerName = customerName;
        this.customerEmail = customerEmail;
        this.items.clear();
        this.items.addAll(items);
        // Always computed here, never taken from the client.
        this.total = items.stream().map(LineItem::lineTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** Postgres keeps microseconds, so extra digits would change after a reload. */
    private static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    public UUID getId() { return id; }
    public String getCustomerName() { return customerName; }
    public String getCustomerEmail() { return customerEmail; }
    public List<LineItem> getItems() { return List.copyOf(items); }
    public OrderStatus getStatus() { return status; }
    public BigDecimal getTotal() { return total; }
    public String getRequestHash() { return requestHash; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}

package com.dhanush.orders.order;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.math.BigDecimal;

@Embeddable
public record LineItem(
        @Column(nullable = false, length = 200) String product,
        @Column(nullable = false) int quantity,
        @Column(nullable = false, precision = 10, scale = 2) BigDecimal price) {

    public BigDecimal lineTotal() {
        return price.multiply(BigDecimal.valueOf(quantity));
    }
}

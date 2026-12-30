package com.dhanush.orders.order;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The order rules on their own, without Spring or a database. */
class OrderTest {

    private static Order orderIn(OrderStatus status) {
        Order order = new Order("Asha", "asha@example.com",
                List.of(new LineItem("Silk scarf", 2, new BigDecimal("499.50"))), null, null);
        switch (status) {
            case PENDING -> { }
            case PAID -> order.changeStatus(OrderStatus.PAID);
            case SHIPPED -> {
                order.changeStatus(OrderStatus.PAID);
                order.changeStatus(OrderStatus.SHIPPED);
            }
            case CANCELLED -> order.changeStatus(OrderStatus.CANCELLED);
        }
        return order;
    }

    @Test
    void aNewOrderIsPendingAndItsTotalIsTheSumOfItsLines() {
        Order order = new Order("Asha", "asha@example.com", List.of(
                new LineItem("Silk scarf", 2, new BigDecimal("499.50")),
                new LineItem("Belt", 1, new BigDecimal("0.10"))), null, null);

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING);
        assertThat(order.getTotal()).isEqualByComparingTo("999.10");
        assertThat(order.getUpdatedAt()).isEqualTo(order.getCreatedAt());
    }

    @ParameterizedTest
    @CsvSource({
            "PENDING,   PENDING,   false", "PENDING,   PAID,      true",
            "PENDING,   SHIPPED,   false", "PENDING,   CANCELLED, true",
            "PAID,      PENDING,   false", "PAID,      PAID,      false",
            "PAID,      SHIPPED,   true",  "PAID,      CANCELLED, true",
            "SHIPPED,   PENDING,   false", "SHIPPED,   PAID,      false",
            "SHIPPED,   SHIPPED,   false", "SHIPPED,   CANCELLED, false",
            "CANCELLED, PENDING,   false", "CANCELLED, PAID,      false",
            "CANCELLED, SHIPPED,   false", "CANCELLED, CANCELLED, false"})
    void everyStatusChangeIsAllowedOrRefused(OrderStatus from, OrderStatus to, boolean allowed) {
        Order order = orderIn(from);
        if (allowed) {
            order.changeStatus(to);
            assertThat(order.getStatus()).isEqualTo(to);
        } else {
            assertThatThrownBy(() -> order.changeStatus(to)).isInstanceOf(InvalidOrderStateException.class);
            assertThat(order.getStatus()).isEqualTo(from);
        }
    }

    @Test
    void editingAPendingOrderRecalculatesTheTotal() {
        Order order = orderIn(OrderStatus.PENDING);
        order.updateDetails("Ravi", "ravi@example.com", List.of(new LineItem("Jacket", 3, new BigDecimal("1000.00"))));

        assertThat(order.getCustomerName()).isEqualTo("Ravi");
        assertThat(order.getTotal()).isEqualByComparingTo("3000.00");
    }

    @ParameterizedTest
    @EnumSource(value = OrderStatus.class, names = "PENDING", mode = EnumSource.Mode.EXCLUDE)
    void onlyAPendingOrderCanBeEdited(OrderStatus status) {
        Order order = orderIn(status);
        assertThatThrownBy(() -> order.updateDetails("Ravi", "ravi@example.com", List.of()))
                .isInstanceOf(InvalidOrderStateException.class);
        assertThat(order.getCustomerName()).isEqualTo("Asha");
    }
}

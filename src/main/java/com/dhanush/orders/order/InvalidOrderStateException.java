package com.dhanush.orders.order;

/** The change is not allowed for an order in its current status. */
public class InvalidOrderStateException extends RuntimeException {

    public InvalidOrderStateException(String message) {
        super(message);
    }
}

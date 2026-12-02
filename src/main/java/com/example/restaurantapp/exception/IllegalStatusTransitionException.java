package com.example.restaurantapp.exception;

import com.example.restaurantapp.enums.OrderStatus;

public class IllegalStatusTransitionException extends RuntimeException {

    public IllegalStatusTransitionException(OrderStatus current, OrderStatus next) {
        super("Cannot change order status from " + current + " to " + next
                + "; allowed: " + current.allowedNext());
    }
}

package com.example.restaurantapp.enums;

import lombok.Getter;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Order lifecycle. Allowed transitions live next to the states, so the state
 * machine is a single lookup instead of one class per state.
 *
 * <pre>
 * PREPARING --> DELIVERING --> DELIVERED
 *     |              |
 *     +--------------+--> CANCELLED
 * </pre>
 */
@Getter
public enum OrderStatus {
    PREPARING(0),
    DELIVERING(1),
    DELIVERED(2),
    CANCELLED(3);

    private static final Map<Integer, OrderStatus> BY_VALUE = Arrays.stream(values())
            .collect(Collectors.toUnmodifiableMap(OrderStatus::getValue, Function.identity()));

    /** Persisted value; kept stable so existing rows keep their meaning. */
    private final int value;

    OrderStatus(int value) {
        this.value = value;
    }

    public static OrderStatus fromValue(int value) {
        OrderStatus status = BY_VALUE.get(value);
        if (status == null) {
            throw new IllegalArgumentException("Unknown order status value: " + value);
        }
        return status;
    }

    public Set<OrderStatus> allowedNext() {
        return switch (this) {
            case PREPARING -> EnumSet.of(DELIVERING, CANCELLED);
            case DELIVERING -> EnumSet.of(DELIVERED, CANCELLED);
            case DELIVERED, CANCELLED -> EnumSet.noneOf(OrderStatus.class);
        };
    }

    public boolean canTransitionTo(OrderStatus next) {
        return allowedNext().contains(next);
    }
}

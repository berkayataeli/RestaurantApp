package com.example.restaurantapp.enums;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OrderStatusTest {

    @ParameterizedTest
    @CsvSource({
            "PREPARING, DELIVERING, true",
            "PREPARING, CANCELLED, true",
            "PREPARING, DELIVERED, false",
            "PREPARING, PREPARING, false",
            "DELIVERING, DELIVERED, true",
            "DELIVERING, CANCELLED, true",
            "DELIVERING, PREPARING, false",
            "DELIVERED, CANCELLED, false",
            "CANCELLED, PREPARING, false",
    })
    void transitions(OrderStatus from, OrderStatus to, boolean allowed) {
        assertThat(from.canTransitionTo(to)).isEqualTo(allowed);
    }

    @Test
    void fromValueRoundTrips() {
        for (OrderStatus status : OrderStatus.values()) {
            assertThat(OrderStatus.fromValue(status.getValue())).isEqualTo(status);
        }
        assertThatThrownBy(() -> OrderStatus.fromValue(99)).isInstanceOf(IllegalArgumentException.class);
    }
}

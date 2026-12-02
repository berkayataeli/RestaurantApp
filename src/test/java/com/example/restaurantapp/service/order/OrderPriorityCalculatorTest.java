package com.example.restaurantapp.service.order;

import com.example.restaurantapp.enums.OrderPriorityEnum;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class OrderPriorityCalculatorTest {

    private static final Instant NOW = Instant.parse("2026-01-01T12:00:00Z");
    private final OrderPriorityCalculator calculator = new OrderPriorityCalculator(Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void priorityGrowsWithWaitingTime() {
        assertThat(calculator.priorityOf(NOW.minus(Duration.ofMinutes(10)))).isEqualTo(OrderPriorityEnum.LOW);
        assertThat(calculator.priorityOf(NOW.minus(Duration.ofMinutes(30)))).isEqualTo(OrderPriorityEnum.LOW);
        assertThat(calculator.priorityOf(NOW.minus(Duration.ofMinutes(31)))).isEqualTo(OrderPriorityEnum.MEDIUM);
        assertThat(calculator.priorityOf(NOW.minus(Duration.ofMinutes(61)))).isEqualTo(OrderPriorityEnum.HIGH);
    }
}

package com.example.restaurantapp.service.order;

import com.example.restaurantapp.enums.OrderPriorityEnum;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/** How urgently the kitchen should handle an order that is still being prepared. */
@Component
@RequiredArgsConstructor
public class OrderPriorityCalculator {

    static final Duration HIGH_AFTER = Duration.ofHours(1);
    static final Duration MEDIUM_AFTER = Duration.ofMinutes(30);

    private final Clock clock;

    public OrderPriorityEnum priorityOf(Instant createdTime) {
        Duration waiting = Duration.between(createdTime, clock.instant());
        if (waiting.compareTo(HIGH_AFTER) > 0) {
            return OrderPriorityEnum.HIGH;
        }
        if (waiting.compareTo(MEDIUM_AFTER) > 0) {
            return OrderPriorityEnum.MEDIUM;
        }
        return OrderPriorityEnum.LOW;
    }
}

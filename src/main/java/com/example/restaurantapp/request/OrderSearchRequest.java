package com.example.restaurantapp.request;

import com.example.restaurantapp.enums.OrderStatus;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/**
 * Search filters, bound from query parameters. Customers and restaurants are always scoped to
 * themselves by the service; only admins choose {@code restaurantId} / {@code customerId} freely,
 * and must give at least one of them (an unscoped search would scan every order).
 */
public record OrderSearchRequest(
        Long restaurantId,
        Long customerId,
        OrderStatus status,
        @Min(0) Integer page,
        @Min(1) @Max(MAX_PAGE_SIZE) Integer size
) {
    public static final int DEFAULT_PAGE_SIZE = 20;
    public static final int MAX_PAGE_SIZE = 100;

    public boolean isScoped() {
        return restaurantId != null || customerId != null;
    }

    public OrderSearchRequest withRestaurantId(Long value) {
        return new OrderSearchRequest(value, customerId, status, page, size);
    }

    public OrderSearchRequest withCustomerId(Long value) {
        return new OrderSearchRequest(restaurantId, value, status, page, size);
    }

    public int pageOrDefault() {
        return page == null ? 0 : page;
    }

    public int sizeOrDefault() {
        return size == null ? DEFAULT_PAGE_SIZE : size;
    }
}

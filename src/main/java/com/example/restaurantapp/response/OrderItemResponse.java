package com.example.restaurantapp.response;

import com.example.restaurantapp.dto.OrderItemView;

import java.math.BigDecimal;
import java.util.List;

public record OrderItemResponse(Long foodId, String name, int quantity, BigDecimal unitPrice) {

    public static OrderItemResponse from(OrderItemView view) {
        return new OrderItemResponse(view.foodId(), view.name(), view.quantity(), view.unitPrice());
    }

    public static BigDecimal total(List<OrderItemResponse> items) {
        return items.stream()
                .map(i -> i.unitPrice().multiply(BigDecimal.valueOf(i.quantity())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}

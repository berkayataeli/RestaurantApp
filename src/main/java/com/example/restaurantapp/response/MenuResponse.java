package com.example.restaurantapp.response;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.util.List;

public record MenuResponse(Long restaurantId, DayOfWeek dayOfWeek, List<FoodDto> foods) {

    public record FoodDto(Long foodId, String name, String type, String description, BigDecimal price) {
    }
}

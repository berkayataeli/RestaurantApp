package com.example.restaurantapp.response;

import com.example.restaurantapp.dbmodel.Food;

import java.math.BigDecimal;

public record FoodResponse(Long foodId, Long restaurantId, String name, String type, String description,
                           BigDecimal price, boolean active) {

    public static FoodResponse from(Food food) {
        return new FoodResponse(food.getFoodId(), food.getRestaurantId(), food.getName(), food.getType(),
                food.getDescription(), food.getPrice(), food.isActive());
    }
}

package com.example.restaurantapp.request;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/** Partial update: only non-null fields are changed. */
public record FoodUpdateRequest(
        @Size(min = 1, max = 255) String name,
        @Size(min = 1, max = 64) String type,
        @Size(max = 1000) String description,
        @DecimalMin("0.01") @Digits(integer = 8, fraction = 2) BigDecimal price,
        Boolean active
) {
}

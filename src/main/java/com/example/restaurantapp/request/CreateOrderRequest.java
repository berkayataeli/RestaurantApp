package com.example.restaurantapp.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/** The ordering customer is the authenticated user, so it is not part of the body. */
public record CreateOrderRequest(
        @NotNull Long restaurantId,
        @NotEmpty @Size(max = 50) List<@NotNull @Valid OrderLine> items
) {

    public record OrderLine(
            @NotNull Long foodId,
            @NotNull @Min(1) @Max(100) Integer quantity
    ) {
    }
}

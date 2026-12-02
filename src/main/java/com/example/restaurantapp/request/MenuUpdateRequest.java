package com.example.restaurantapp.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.Set;

/** The complete list of foods on the menu for that day (replaces the previous list). */
public record MenuUpdateRequest(@NotNull @Size(max = 200) Set<@NotNull Long> foodIds) {
}

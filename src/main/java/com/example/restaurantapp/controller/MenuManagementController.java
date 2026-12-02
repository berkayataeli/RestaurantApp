package com.example.restaurantapp.controller;

import com.example.restaurantapp.request.FoodRequest;
import com.example.restaurantapp.request.FoodUpdateRequest;
import com.example.restaurantapp.request.MenuUpdateRequest;
import com.example.restaurantapp.response.FoodResponse;
import com.example.restaurantapp.security.CurrentUser;
import com.example.restaurantapp.service.menu.MenuManagementService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.time.DayOfWeek;

/** Restaurant staff (own restaurant) and admins. Reading menus stays public in MenuController. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/restaurants/{restaurantId}")
public class MenuManagementController {

    private final MenuManagementService menuManagementService;

    @PostMapping("/foods")
    public ResponseEntity<FoodResponse> createFood(CurrentUser user, @PathVariable @Positive Long restaurantId,
                                                   @Valid @RequestBody FoodRequest request) {
        FoodResponse food = menuManagementService.createFood(user, restaurantId, request);
        return ResponseEntity.created(URI.create("/api/restaurants/" + restaurantId + "/foods/" + food.foodId()))
                .body(food);
    }

    @PatchMapping("/foods/{foodId}")
    public FoodResponse updateFood(CurrentUser user, @PathVariable @Positive Long restaurantId,
                                   @PathVariable @Positive Long foodId, @Valid @RequestBody FoodUpdateRequest request) {
        return menuManagementService.updateFood(user, restaurantId, foodId, request);
    }

    @PutMapping("/menus/{dayOfWeek}")
    public ResponseEntity<Void> replaceMenu(CurrentUser user, @PathVariable @Positive Long restaurantId,
                                            @PathVariable DayOfWeek dayOfWeek, @Valid @RequestBody MenuUpdateRequest request) {
        menuManagementService.replaceMenu(user, restaurantId, dayOfWeek, request);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/menus/{dayOfWeek}")
    public ResponseEntity<Void> deleteMenu(CurrentUser user, @PathVariable @Positive Long restaurantId,
                                           @PathVariable DayOfWeek dayOfWeek) {
        menuManagementService.deleteMenu(user, restaurantId, dayOfWeek);
        return ResponseEntity.noContent().build();
    }
}

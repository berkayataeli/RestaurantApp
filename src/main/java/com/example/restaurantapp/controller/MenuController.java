package com.example.restaurantapp.controller;

import com.example.restaurantapp.response.MenuResponse;
import com.example.restaurantapp.service.menu.MenuService;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.DayOfWeek;
import java.time.Duration;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/restaurants/{restaurantId}/menus")
public class MenuController {

    /** Lets browsers / CDN serve repeat menu views without reaching the application at all. */
    private static final CacheControl MENU_CACHE_CONTROL = CacheControl.maxAge(Duration.ofSeconds(60)).cachePublic();

    private final MenuService menuService;

    @GetMapping("/{dayOfWeek}")
    public ResponseEntity<MenuResponse> getMenu(@PathVariable @Positive Long restaurantId,
                                                @PathVariable DayOfWeek dayOfWeek) {
        return ResponseEntity.ok()
                .cacheControl(MENU_CACHE_CONTROL)
                .body(menuService.getMenu(restaurantId, dayOfWeek));
    }
}

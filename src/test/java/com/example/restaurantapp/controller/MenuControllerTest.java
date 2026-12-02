package com.example.restaurantapp.controller;

import com.example.restaurantapp.exception.ResourceNotFoundException;
import com.example.restaurantapp.response.MenuResponse;
import com.example.restaurantapp.security.SecurityConfig;
import org.springframework.context.annotation.Import;
import com.example.restaurantapp.service.menu.MenuService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.DayOfWeek;
import java.util.List;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(MenuController.class)
@Import(SecurityConfig.class)
class MenuControllerTest {

    @Autowired
    private MockMvc mockMvc;
    @MockitoBean
    private MenuService menuService;

    @Test
    void returnsMenuWithCacheHeadersAndAcceptsAnyDayCase() throws Exception {
        when(menuService.getMenu(1L, DayOfWeek.MONDAY)).thenReturn(new MenuResponse(1L, DayOfWeek.MONDAY, List.of()));

        mockMvc.perform(get("/api/restaurants/1/menus/monday"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "max-age=60, public"))
                .andExpect(jsonPath("$.dayOfWeek").value("MONDAY"));
    }

    @Test
    void unknownMenuIs404() throws Exception {
        when(menuService.getMenu(1L, DayOfWeek.SUNDAY)).thenThrow(ResourceNotFoundException.menu(1L, DayOfWeek.SUNDAY));

        mockMvc.perform(get("/api/restaurants/1/menus/Sunday"))
                .andExpect(status().isNotFound());
    }

    @Test
    void invalidDayOrRestaurantIs400() throws Exception {
        mockMvc.perform(get("/api/restaurants/1/menus/Funday")).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/restaurants/0/menus/Monday")).andExpect(status().isBadRequest());
        verifyNoInteractions(menuService);
    }
}

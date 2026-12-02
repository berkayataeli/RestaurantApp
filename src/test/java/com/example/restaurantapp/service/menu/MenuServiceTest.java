package com.example.restaurantapp.service.menu;

import com.example.restaurantapp.dataaccess.FoodRepository;
import com.example.restaurantapp.dataaccess.MenuRepository;
import com.example.restaurantapp.dbmodel.Food;
import com.example.restaurantapp.exception.ResourceNotFoundException;
import com.example.restaurantapp.mapper.MenuMapper;
import com.example.restaurantapp.response.MenuResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MenuServiceTest {

    @Mock
    private MenuRepository menuRepository;
    @Mock
    private FoodRepository foodRepository;
    @Mock
    private MenuMapper menuMapper;
    @InjectMocks
    private MenuService menuService;

    @Test
    void returnsMenuWithSingleQueryWhenFoodsExist() {
        Food food = new Food();
        food.setFoodId(1L);
        List<MenuResponse.FoodDto> dtos = List.of(new MenuResponse.FoodDto(1L, "Arancini", "STARTER", null, BigDecimal.TEN));
        when(foodRepository.findActiveMenuFoods(1L, DayOfWeek.MONDAY)).thenReturn(List.of(food));
        when(menuMapper.toFoodDtos(List.of(food))).thenReturn(dtos);

        MenuResponse response = menuService.getMenu(1L, DayOfWeek.MONDAY);

        assertThat(response.restaurantId()).isEqualTo(1L);
        assertThat(response.dayOfWeek()).isEqualTo(DayOfWeek.MONDAY);
        assertThat(response.foods()).isEqualTo(dtos);
        verifyNoInteractions(menuRepository);
    }

    @Test
    void returnsEmptyMenuWhenMenuExistsWithoutActiveFoods() {
        when(foodRepository.findActiveMenuFoods(1L, DayOfWeek.MONDAY)).thenReturn(List.of());
        when(menuRepository.existsByRestaurantIdAndDayOfWeek(1L, DayOfWeek.MONDAY)).thenReturn(true);
        when(menuMapper.toFoodDtos(List.of())).thenReturn(List.of());

        assertThat(menuService.getMenu(1L, DayOfWeek.MONDAY).foods()).isEmpty();
    }

    @Test
    void throwsNotFoundWhenMenuDoesNotExist() {
        when(foodRepository.findActiveMenuFoods(1L, DayOfWeek.SUNDAY)).thenReturn(List.of());
        when(menuRepository.existsByRestaurantIdAndDayOfWeek(1L, DayOfWeek.SUNDAY)).thenReturn(false);

        assertThatThrownBy(() -> menuService.getMenu(1L, DayOfWeek.SUNDAY))
                .isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(menuMapper);
    }
}

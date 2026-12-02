package com.example.restaurantapp.service.menu;

import com.example.restaurantapp.config.CacheConfig;
import com.example.restaurantapp.dataaccess.FoodRepository;
import com.example.restaurantapp.dataaccess.MenuRepository;
import com.example.restaurantapp.dbmodel.Food;
import com.example.restaurantapp.exception.ResourceNotFoundException;
import com.example.restaurantapp.mapper.MenuMapper;
import com.example.restaurantapp.response.MenuResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class MenuService {

    private final MenuRepository menuRepository;
    private final FoodRepository foodRepository;
    private final MenuMapper menuMapper;

    /**
     * sync = true: with the in-process cache, concurrent misses for one key load it once.
     * With Redis it is best-effort (no distributed lock); the extra loads on expiry are
     * a single indexed query each, and the HTTP Cache-Control header absorbs most repeats.
     */
    @Cacheable(cacheNames = CacheConfig.MENU_CACHE, sync = true,
            key = "T(com.example.restaurantapp.service.menu.MenuCacheEvictor).key(#restaurantId, #dayOfWeek)")
    @Transactional(readOnly = true)
    public MenuResponse getMenu(Long restaurantId, DayOfWeek dayOfWeek) {
        log.debug("Loading menu restaurant={} day={}", restaurantId, dayOfWeek);
        List<Food> foods = foodRepository.findActiveMenuFoods(restaurantId, dayOfWeek);
        // The existence check only runs on the rare empty result, keeping the common path at one query.
        if (foods.isEmpty() && !menuRepository.existsByRestaurantIdAndDayOfWeek(restaurantId, dayOfWeek)) {
            throw ResourceNotFoundException.menu(restaurantId, dayOfWeek);
        }
        return new MenuResponse(restaurantId, dayOfWeek, menuMapper.toFoodDtos(foods));
    }
}

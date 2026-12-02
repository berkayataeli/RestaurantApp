package com.example.restaurantapp.service.menu;

import com.example.restaurantapp.dataaccess.FoodRepository;
import com.example.restaurantapp.dataaccess.MenuItemRepository;
import com.example.restaurantapp.dataaccess.MenuRepository;
import com.example.restaurantapp.dataaccess.RestaurantRepository;
import com.example.restaurantapp.dbmodel.Food;
import com.example.restaurantapp.dbmodel.Menu;
import com.example.restaurantapp.dbmodel.MenuItem;
import com.example.restaurantapp.exception.UnprocessableRequestException;
import com.example.restaurantapp.exception.ResourceNotFoundException;
import com.example.restaurantapp.request.FoodRequest;
import com.example.restaurantapp.request.FoodUpdateRequest;
import com.example.restaurantapp.request.MenuUpdateRequest;
import com.example.restaurantapp.response.FoodResponse;
import com.example.restaurantapp.security.CurrentUser;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** Menu and food maintenance by restaurant staff (own restaurant) or admins. */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class MenuManagementService {

    private final RestaurantRepository restaurantRepository;
    private final FoodRepository foodRepository;
    private final MenuRepository menuRepository;
    private final MenuItemRepository menuItemRepository;
    private final MenuCacheEvictor menuCacheEvictor;

    public FoodResponse createFood(CurrentUser user, Long restaurantId, FoodRequest request) {
        checkCanManage(user, restaurantId);
        Food food = new Food();
        food.setRestaurantId(restaurantId);
        food.setName(request.name());
        food.setType(request.type());
        food.setDescription(request.description());
        food.setPrice(request.price());
        food.setActive(true);
        foodRepository.save(food);
        // A new food is on no menu yet, so no cache entry changes.
        log.info("Food {} created for restaurant {} by {}", food.getFoodId(), restaurantId, user.username());
        return FoodResponse.from(food);
    }

    /** Price / name / active changes show up on every menu that lists the food. */
    public FoodResponse updateFood(CurrentUser user, Long restaurantId, Long foodId, FoodUpdateRequest request) {
        checkCanManage(user, restaurantId);
        Food food = foodRepository.findByFoodIdAndRestaurantId(foodId, restaurantId)
                .orElseThrow(() -> new ResourceNotFoundException("Food not found: " + foodId));
        if (request.name() != null) food.setName(request.name());
        if (request.type() != null) food.setType(request.type());
        if (request.description() != null) food.setDescription(request.description());
        if (request.price() != null) food.setPrice(request.price());
        if (request.active() != null) food.setActive(request.active());
        menuCacheEvictor.evictAllDaysAfterCommit(restaurantId);
        log.info("Food {} of restaurant {} updated by {}", foodId, restaurantId, user.username());
        return FoodResponse.from(food);
    }

    /** Replaces the day's food list, creating the menu if it does not exist yet. */
    public void replaceMenu(CurrentUser user, Long restaurantId, DayOfWeek dayOfWeek, MenuUpdateRequest request) {
        checkCanManage(user, restaurantId);
        Set<Long> foodIds = request.foodIds();
        if (!foodIds.isEmpty()) {
            Set<Long> own = foodRepository.findByRestaurantIdAndFoodIdIn(restaurantId, foodIds).stream()
                    .map(Food::getFoodId).collect(Collectors.toSet());
            List<Long> foreign = foodIds.stream().filter(id -> !own.contains(id)).sorted().toList();
            if (!foreign.isEmpty()) {
                throw new UnprocessableRequestException("Foods do not belong to restaurant " + restaurantId + ": " + foreign);
            }
        }

        Menu menu = menuRepository.findByRestaurantIdAndDayOfWeek(restaurantId, dayOfWeek).orElseGet(() -> {
            Menu created = new Menu();
            created.setRestaurantId(restaurantId);
            created.setDayOfWeek(dayOfWeek);
            return menuRepository.save(created);
        });
        menuItemRepository.deleteByMenuId(menu.getMenuId());
        menuItemRepository.saveAll(foodIds.stream().map(foodId -> {
            MenuItem item = new MenuItem();
            item.setMenuId(menu.getMenuId());
            item.setFoodId(foodId);
            return item;
        }).toList());

        menuCacheEvictor.evictAfterCommit(restaurantId, dayOfWeek);
        log.info("Menu {} {} replaced with {} foods by {}", restaurantId, dayOfWeek, foodIds.size(), user.username());
    }

    public void deleteMenu(CurrentUser user, Long restaurantId, DayOfWeek dayOfWeek) {
        checkCanManage(user, restaurantId);
        Menu menu = menuRepository.findByRestaurantIdAndDayOfWeek(restaurantId, dayOfWeek)
                .orElseThrow(() -> ResourceNotFoundException.menu(restaurantId, dayOfWeek));
        menuItemRepository.deleteByMenuId(menu.getMenuId());
        menuRepository.delete(menu);
        menuCacheEvictor.evictAfterCommit(restaurantId, dayOfWeek);
        log.info("Menu {} {} deleted by {}", restaurantId, dayOfWeek, user.username());
    }

    private void checkCanManage(CurrentUser user, Long restaurantId) {
        if (!user.canManageRestaurant(restaurantId)) {
            throw new AccessDeniedException("Not allowed to manage restaurant " + restaurantId);
        }
        if (!restaurantRepository.existsById(restaurantId)) {
            throw ResourceNotFoundException.restaurant(restaurantId);
        }
    }
}

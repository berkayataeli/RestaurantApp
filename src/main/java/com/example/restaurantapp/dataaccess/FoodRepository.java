package com.example.restaurantapp.dataaccess;

import com.example.restaurantapp.dbmodel.Food;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.DayOfWeek;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface FoodRepository extends JpaRepository<Food, Long> {

    /** Active foods of one restaurant's menu for a day, in a single query. */
    @Query("""
            SELECT f FROM Food f
              JOIN MenuItem mi ON mi.foodId = f.foodId
              JOIN Menu m ON m.menuId = mi.menuId
             WHERE m.restaurantId = :restaurantId
               AND m.dayOfWeek = :dayOfWeek
               AND f.active = true
             ORDER BY f.type ASC, f.foodId ASC
            """)
    List<Food> findActiveMenuFoods(@Param("restaurantId") Long restaurantId,
                                   @Param("dayOfWeek") DayOfWeek dayOfWeek);

    List<Food> findByRestaurantIdAndActiveTrueAndFoodIdIn(Long restaurantId, Collection<Long> foodIds);

    List<Food> findByRestaurantIdAndFoodIdIn(Long restaurantId, Collection<Long> foodIds);

    Optional<Food> findByFoodIdAndRestaurantId(Long foodId, Long restaurantId);
}

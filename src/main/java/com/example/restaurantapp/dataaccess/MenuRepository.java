package com.example.restaurantapp.dataaccess;

import com.example.restaurantapp.dbmodel.Menu;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.DayOfWeek;
import java.util.Optional;

public interface MenuRepository extends JpaRepository<Menu, Long> {

    boolean existsByRestaurantIdAndDayOfWeek(Long restaurantId, DayOfWeek dayOfWeek);

    Optional<Menu> findByRestaurantIdAndDayOfWeek(Long restaurantId, DayOfWeek dayOfWeek);
}

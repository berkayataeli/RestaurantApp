package com.example.restaurantapp.dataaccess;

import com.example.restaurantapp.dbmodel.Restaurant;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RestaurantRepository extends JpaRepository<Restaurant, Long> {

    boolean existsByRestaurantIdAndActiveTrue(Long restaurantId);
}

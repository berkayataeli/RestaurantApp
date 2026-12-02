package com.example.restaurantapp.dataaccess;

import com.example.restaurantapp.dbmodel.MenuItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MenuItemRepository extends JpaRepository<MenuItem, Long> {

    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM MenuItem mi WHERE mi.menuId = :menuId")
    int deleteByMenuId(@Param("menuId") Long menuId);
}

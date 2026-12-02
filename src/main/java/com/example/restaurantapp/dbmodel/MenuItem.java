package com.example.restaurantapp.dbmodel;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "MENU_ITEM")
@Getter
@Setter
@NoArgsConstructor
public class MenuItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "MENU_ITEM_ID")
    private Long menuItemId;

    @Column(name = "MENU_ID", nullable = false)
    private Long menuId;

    @Column(name = "FOOD_ID", nullable = false)
    private Long foodId;
}

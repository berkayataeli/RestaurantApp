package com.example.restaurantapp.dbmodel;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.DayOfWeek;

@Entity
@Table(name = "MENU", uniqueConstraints = @UniqueConstraint(columnNames = {"RESTAURANT_ID", "DAY_OF_WEEK"}))
@Getter
@Setter
@NoArgsConstructor
public class Menu {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "MENU_ID")
    private Long menuId;

    @Column(name = "RESTAURANT_ID", nullable = false)
    private Long restaurantId;

    @Enumerated(EnumType.STRING)
    @Column(name = "DAY_OF_WEEK", nullable = false, length = 16)
    private DayOfWeek dayOfWeek;
}

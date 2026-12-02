package com.example.restaurantapp.mapper;

import com.example.restaurantapp.dbmodel.Food;
import com.example.restaurantapp.response.MenuResponse;
import org.mapstruct.Mapper;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

import java.util.List;

@Mapper(componentModel = MappingConstants.ComponentModel.SPRING, unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface MenuMapper {

    MenuResponse.FoodDto toFoodDto(Food food);

    List<MenuResponse.FoodDto> toFoodDtos(List<Food> foods);
}

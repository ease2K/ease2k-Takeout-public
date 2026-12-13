package com.ease2k.mapper;

import com.ease2k.entity.DishFlavor;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface DishFlavorMapper {

    /** 批量清理菜品的关联数据。 */
    void deleteByDishIds(@Param("ids") List<Long> ids);

    /** 按菜品和口味组 ID 顺序批量读取，保持结算时的规格顺序。 */
    List<DishFlavor> listByDishIds(@Param("ids") List<Long> ids);

    /**
     * 批量插入口味数据
     * @param flavors
     */
    void insertBatch(List<DishFlavor> flavors);

    /**
     * 根据菜品id删除口味数据
     * @param dishId
     */
    @Delete("delete from dish_flavor where dish_id = #{dishId}")
    void deleteByDishId(Long dishId);

    /**
     * 按口味组 ID 排序，保证菜单展示和结算校验使用相同的选项顺序
     * @param dishId 菜品 ID
     * @return 菜品的口味组列表
     */
    @Select("select * from dish_flavor where dish_id = #{dishId} order by id")
    List<DishFlavor> getByDishId(Long dishId);
}

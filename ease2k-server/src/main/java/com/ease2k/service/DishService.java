package com.ease2k.service;

import com.ease2k.dto.DishDTO;
import com.ease2k.dto.DishPageQueryDTO;
import com.ease2k.entity.Dish;
import com.ease2k.result.PageResult;
import com.ease2k.vo.DishVO;

import java.util.List;

public interface DishService {

    /** 批量查询整份菜单的在售菜品。 */
    List<DishVO> listMenuWithFlavor();

    /**
     * 新增菜品和口味数据
     * @param dishDTO
     */
    public void saveWithFlavor(DishDTO dishDTO);

    /**
     * 菜品分页查询
     * @param dishPageQueryDTO
     * @return
     */
    PageResult pageQuery(DishPageQueryDTO dishPageQueryDTO);

    /**
     * 批量删除菜品
     * @param ids
     */
    void deleteBatch(List<Long> ids);

    /**
     * 根据id查询菜品和对应的口味
     * @param id
     * @return
     */
    DishVO getByIdWithFlavor(Long id);

    /**
     * 修改菜品和对应的口味数据
     * @param dishDTO
     */
    Long updateWithFlavor(DishDTO dishDTO);

    /**
     * 起售或停售菜品，返回菜品分类 ID
     */
    Long startOrStop(Integer status, Long id);

    /**
     * 根据分类id查询可加入套餐的在售菜品
     * @param categoryId 分类id
     */
    List<Dish> list(Long categoryId);

    /**
     * 根据分类id查询菜品和口味
     * @param dish
     * @return
     */
    List<DishVO> listWithFlavor(Dish dish);
}

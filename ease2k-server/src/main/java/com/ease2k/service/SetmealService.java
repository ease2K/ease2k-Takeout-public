package com.ease2k.service;

import com.ease2k.dto.SetmealDTO;
import com.ease2k.dto.SetmealPageQueryDTO;
import com.ease2k.entity.Setmeal;
import com.ease2k.mapper.SetmealDrinkMapper.DrinkOption;
import com.ease2k.result.PageResult;
import com.ease2k.vo.DishItemVO;
import com.ease2k.vo.SetmealVO;

import java.util.List;

public interface SetmealService {

    /**
     * 新增套餐和菜品关联数据
     *
     * @param setmealDTO
     */
    void saveWithDish(SetmealDTO setmealDTO);

    /**
     * 分页查询
     *
     * @param setmealPageQueryDTO
     * @return
     */
    PageResult pageQuery(SetmealPageQueryDTO setmealPageQueryDTO);

    /**
     * 根据id查询套餐和菜品关联数据
     *
     * @param id
     */
    SetmealVO getByIdWithDish(Long id);

    /**
     * 修改套餐和菜品关联数据
     *
     * @param setmealDTO
     */
    void update(SetmealDTO setmealDTO);

    /**
     * 套餐启用、禁用
     *
     * @param status
     * @param id
     */
    void startOrStop(Integer status, Long id);

    /**
     * 批量删除已停售的套餐及其菜品关联
     * @param ids 套餐id
     */
    void deleteBatch(List<Long> ids);

    /**
     * 条件查询
     * @param setmeal
     * @return
     */
    List<Setmeal> list(Setmeal setmeal);

    List<DrinkOption> listMenuDrinkOptions(Long categoryId);

    /**
     * 根据套餐id查询包含的菜品列表
     * @param id
     * @return
     */
    List<DishItemVO> getDishItemById(Long id);
}

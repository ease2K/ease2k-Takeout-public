package com.ease2k.mapper;

import com.ease2k.entity.SetmealDish;
import com.ease2k.vo.DishItemVO;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface SetmealDishMapper {

    /** 批量清理套餐的关联数据。 */
    void deleteBySetmealIds(@Param("ids") List<Long> ids);

    /**
     * 根据菜品id查询套餐id
     * @param dishIds
     * @return
     */
    List<Long> getSetmealIdsByDishIds(@Param("dishIds") List<Long> dishIds);

    void insertBatch(@Param("setmealDishes") List<SetmealDish> setmealDishes);

    @Select("select * from setmeal_dish where setmeal_id = #{setmealId} order by id")
    List<SetmealDish> getBySetmealId(Long setmealId);

    @Delete("delete from setmeal_dish where setmeal_id = #{setmealId}")
    void deleteBySetmealId(Long setmealId);

    /** 上架时同时检查历史关联的份数、重复菜品和在售状态。 */
    record DishState(Long dishId, Integer copies, Integer status) {
    }

    /** 保留已删除菜品的关联，避免漏检失效配置。 */
    List<DishState> listStatesForShare(Long setmealId);

    List<DishItemVO> getDishItemBySetmealId(Long setmealId);
}

package com.ease2k.mapper;

import com.ease2k.annotation.AutoFill;
import com.ease2k.dto.SetmealPageQueryDTO;
import com.ease2k.entity.Setmeal;
import com.ease2k.enumeration.OperationType;
import com.ease2k.vo.DishItemVO;
import com.ease2k.vo.SetmealOverViewVO;
import com.ease2k.vo.SetmealVO;
import com.github.pagehelper.Page;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface SetmealMapper {

    /**
     * 根据分类id查询套餐的数量
     * @param id
     * @return
     */
    @Select("select count(id) from setmeal where category_id = #{categoryId}")
    Integer countByCategoryId(Long id);

    SetmealOverViewVO countSetmealOverview();

    @AutoFill(value = OperationType.INSERT)
    void insert(Setmeal setmeal);

    Page<SetmealVO> pageQuery(SetmealPageQueryDTO setmealPageQueryDTO);

    SetmealVO getById(Long id);

    @Select("select sd.name, sd.copies, d.image, d.description from setmeal_dish sd left join dish d on sd.dish_id = d.id where sd.setmeal_id = #{setmealId}")
    List<DishItemVO> getDishItemBySetmealId(Long setmealId);

    @AutoFill(value = OperationType.UPDATE)
    void update(Setmeal setmeal);

    int suspendByDishId(@Param("dishId") Long dishId, @Param("enabledStatus") Integer enabledStatus,
                        @Param("disabledStatus") Integer disabledStatus,
                        @Param("updateTime") LocalDateTime updateTime, @Param("updateUser") Long updateUser);

    int resumeByDishId(@Param("dishId") Long dishId, @Param("enabledStatus") Integer enabledStatus,
                       @Param("disabledStatus") Integer disabledStatus,
                       @Param("updateTime") LocalDateTime updateTime, @Param("updateUser") Long updateUser);

    /**
     * 根据菜品 ID 查询关联套餐，用于清理套餐列表和详情缓存
     * @param dishId 菜品 ID
     * @return 关联套餐的 ID 和分类 ID
     */
    List<Setmeal> listByDishId(Long dishId);

    List<Setmeal> list(Setmeal setmeal);

    @Select("select * from setmeal where id = #{id} for update")
    Setmeal getByIdForUpdate(Long id);

    @Delete("delete from setmeal where id = #{id}")
    void deleteById(Long id);
}

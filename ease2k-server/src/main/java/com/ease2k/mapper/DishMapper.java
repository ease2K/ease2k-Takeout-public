package com.ease2k.mapper;

import com.github.pagehelper.Page;
import com.ease2k.annotation.AutoFill;
import com.ease2k.dto.DishPageQueryDTO;
import com.ease2k.entity.Dish;
import com.ease2k.enumeration.OperationType;
import com.ease2k.vo.DishOverViewVO;
import com.ease2k.vo.DishVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface DishMapper {

    /** 批量查询整份菜单的在售菜品。 */
    List<Dish> listMenu();

    /** 分类删除时只检查是否有关联菜品。 */
    @Select("SELECT EXISTS(SELECT 1 FROM dish WHERE category_id = #{categoryId})")
    boolean existsByCategoryId(Long categoryId);

    /** 按主键顺序锁定整批菜品，供删除前校验。 */
    List<Dish> listForUpdate(@Param("ids") List<Long> ids);

    /** 删除已锁定且通过校验的菜品。 */
    void deleteByIds(@Param("ids") List<Long> ids);

    DishOverViewVO countDishOverview();

    @AutoFill(value = OperationType.INSERT)
    void insert(Dish dish);

    /**
     * 菜品分页查询
     * @param dishPageQueryDTO
     * @return
     */
    Page<DishVO> pageQuery(DishPageQueryDTO dishPageQueryDTO);

    /**
     * 根据id查询菜品
     * @param id
     * @return
     */
    @Select("select * from dish where id = #{id}")
    Dish getById(Long id);

    @Select("select * from dish where id = #{id} for update")
    Dish getByIdForUpdate(Long id);

    /**
     * 修改菜品
     * @param dish
     */
    @AutoFill(value = OperationType.UPDATE)
    void update(Dish dish);

    /**
     * 根据分类id查询菜品
     * @param dish
     * @return
     */
    List<Dish> list(Dish dish);
}

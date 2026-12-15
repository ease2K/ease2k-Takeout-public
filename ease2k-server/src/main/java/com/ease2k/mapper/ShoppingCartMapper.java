package com.ease2k.mapper;

import com.ease2k.entity.ShoppingCart;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface ShoppingCartMapper {

    /**
     * 动态条件查询
     * @param shoppingCart
     * @return
     */
    List<ShoppingCart> list(ShoppingCart shoppingCart);

    /** 加减购返回完整购物车时用普通查询读取。 */
    List<ShoppingCart> listByUserId(@Param("userId") Long userId);

    /**
     * 查询并锁定当前用户下单用的购物车条目
     */
    List<ShoppingCart> listByUserIdForUpdate(@Param("userId") Long userId);

    /**
     * 查询并锁定当前用户购物车中对应的商品
     * @param shoppingCart
     * @return
     */
    ShoppingCart getForUpdate(ShoppingCart shoppingCart);

    /**
     * 再次加购同一规格时，同时更新数量和单价
     * @param shoppingCart 包含记录 ID、加购后数量和当前单价的购物车条目
     */
    @Update("update shopping_cart set number = #{number}, amount = #{amount} where id = #{id}")
    void updateNumberAndAmount(ShoppingCart shoppingCart);

    /**
     * 更新购物车数量
     * @param shoppingCart
     */
    @Update("update shopping_cart set number = #{number} where id = #{id}")
    void updateNumberById(ShoppingCart shoppingCart);

    /**
     * 添加购物车
     * @param shoppingCart
     */
    @Insert("insert into shopping_cart(name, image, user_id, dish_id, setmeal_id, dish_flavor, amount, create_time)" +
            "values(#{name}, #{image}, #{userId}, #{dishId}, #{setmealId}, #{dishFlavor}, #{amount}, #{createTime})")
    void insert(ShoppingCart shoppingCart);

    /** 在当前用户范围内批量更新已锁定的条目。 */
    void updateBatch(@Param("userId") Long userId, @Param("items") List<ShoppingCart> items);

    void insertBatch(@Param("items") List<ShoppingCart> items);

    /**
     * 根据主键删除购物车商品
     * @param id
     */
    @Delete("delete from shopping_cart where id = #{id}")
    void deleteById(Long id);

    /**
     * 批量删除当前用户本次下单的购物车条目
     */
    void deleteByUserIdAndIds(@Param("userId") Long userId, @Param("ids") List<Long> ids);

    /**
     * 根据用户ID删除购物车中的商品
     * @param userId
     */
    @Delete("delete from shopping_cart where user_id = #{userId}")
    void DeleteByUserId(Long userId);
}

package com.ease2k.mapper;

import com.ease2k.mapper.SetmealDrinkMapper.DrinkOption;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.math.BigDecimal;
import java.util.List;

/** 结算和再来一单时批量读取并锁定在售商品及规格，直到订单事务结束。 */
@Mapper
public interface CheckoutMapper {
    /** 每个口味组对应一行，无口味组时 flavorOptions 为空。 */
    record DishRow(Long id, BigDecimal price, String flavorOptions, String name, String image) {
    }

    /** 每个饮品选项对应一行，available 表示该饮品是否在售。 */
    record SetmealRow(Long id, BigDecimal price, String drinkName, BigDecimal extraPrice,
                      boolean available, int drinkCount, String name, String image) {
        /** 转为加购和结算共用的饮品选项，统一校验杯数和加价。 */
        public DrinkOption drink() {
            return new DrinkOption(id, drinkName, extraPrice, available, drinkCount);
        }
    }

    /**
     * 批量查询在售菜品及口味，并对读取的记录加共享锁
     * @param ids 去重后的菜品 ID 列表，不能为空
     * @return 按菜品 ID 和口味组 ID 排序的结算记录
     */
    List<DishRow> dishesForShare(@Param("ids") List<Long> ids);

    /**
     * 批量查询在售套餐及饮品选项，并对读取的记录加共享锁
     * @param ids 去重后的套餐 ID 列表，不能为空
     * @return 按套餐 ID 和饮品配置顺序排列的结算记录
     */
    List<SetmealRow> setmealsForShare(@Param("ids") List<Long> ids);
}

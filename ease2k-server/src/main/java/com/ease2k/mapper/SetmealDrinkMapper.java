package com.ease2k.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

@Mapper
public interface SetmealDrinkMapper {
    /** 加购时一次返回套餐基础信息和饮品选项，避免先查套餐再查选项。 */
    record CartRow(Long setmealId, String setmealName, BigDecimal setmealPrice, Integer setmealStatus,
                   String setmealImage, String drinkName, BigDecimal extraPrice, Boolean available,
                   Integer drinkCount) {
    }

    record DrinkSelection(String name, BigDecimal extraPrice) {
    }

    record DrinkOption(Long setmealId, String name, BigDecimal extraPrice, boolean available, int drinkCount) {
        private static final String SEPARATOR = "、";

        public static String defaultSelection(List<DrinkOption> options) {
            DrinkOption first = options.getFirst();
            return String.join(SEPARATOR, Collections.nCopies(first.drinkCount(), first.name()));
        }

        public static Optional<DrinkSelection> availableSelection(List<DrinkOption> options, String selection) {
            String[] names = (selection == null || selection.isBlank() ? defaultSelection(options) : selection)
                    .split(SEPARATOR, -1);
            if (names.length != options.getFirst().drinkCount()) {
                return Optional.empty();
            }

            List<DrinkOption> selected = new ArrayList<>(names.length);
            BigDecimal extraPrice = BigDecimal.ZERO;
            for (String name : names) {
                DrinkOption option = options.stream()
                        .filter(item -> item.available() && item.name().equals(name)).findFirst().orElse(null);
                if (option == null) {
                    return Optional.empty();
                }
                selected.add(option);
                extraPrice = extraPrice.add(option.extraPrice());
            }
            // 同一组饮品按套餐规格顺序保存，交换选择先后仍合并到同一购物车记录。
            selected.sort(Comparator.comparingInt(options::indexOf));
            String flavor = String.join(SEPARATOR, selected.stream().map(DrinkOption::name).toList());
            return Optional.of(new DrinkSelection(flavor, extraPrice));
        }
    }

    List<DrinkOption> list(@Param("setmealIds") List<Long> setmealIds);

    List<CartRow> getCartRows(@Param("setmealId") Long setmealId);

    List<DrinkOption> listByCategoryId(@Param("categoryId") Long categoryId);

    /** 检查饮品引用，不能仅依赖固定菜品关联表。 */
    boolean referencesDishes(@Param("ids") List<Long> ids);

    List<Long> listCategoryIdsByDishIds(@Param("dishIds") List<Long> dishIds);
}

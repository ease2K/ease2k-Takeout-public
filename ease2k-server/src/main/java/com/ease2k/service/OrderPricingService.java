package com.ease2k.service;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONException;
import com.ease2k.constant.MessageConstant;
import com.ease2k.entity.Orders;
import com.ease2k.entity.ShoppingCart;
import com.ease2k.exception.OrderBusinessException;
import com.ease2k.mapper.CheckoutMapper;
import com.ease2k.mapper.CheckoutMapper.DishRow;
import com.ease2k.mapper.CheckoutMapper.SetmealRow;
import com.ease2k.mapper.SetmealDrinkMapper.DrinkOption;
import com.ease2k.mapper.SetmealDrinkMapper.DrinkSelection;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/** 在订单事务内校验当前菜单及规格，统一处理结算和再来一单的价格。 */
@Service
@RequiredArgsConstructor
public class OrderPricingService {
    private static final BigDecimal DELIVERY_FEE = BigDecimal.valueOf(6); // 每单配送费（元）
    private static final int PACK_FEE_PER_ITEM = 1; // 每份商品的打包费（元）

    private final CheckoutMapper checkoutMapper;

    /** 再来一单和本机导入共用商品校验，全部通过后由调用方写入购物袋。 */
    public void refreshItems(List<ShoppingCart> items) {
        Menu menu = loadMenu(items);
        for (ShoppingCart item : items) {
            item.setAmount(currentPrice(item, menu));
            if (item.getDishId() != null) {
                DishRow dish = menu.dishes().get(item.getDishId()).getFirst();
                item.setName(dish.name());
                item.setImage(dish.image());
            } else {
                SetmealRow setmeal = menu.setmeals().get(item.getSetmealId()).getFirst();
                item.setName(setmeal.name());
                item.setImage(setmeal.image());
            }
        }
    }

    /**
     * 校验商品和规格，按当前在售价格计算订单金额
     * @param cart 本次下单已锁定的购物车条目
     * @param order 待写入总金额和打包费的订单
     */
    public void calculateOrderAmount(List<ShoppingCart> cart, Orders order) {
        Menu menu = loadMenu(cart);
        BigDecimal subtotal = BigDecimal.ZERO; // 商品小计，含饮品加价
        int packAmount = 0;
        for (ShoppingCart item : cart) {
            BigDecimal price = currentPrice(item, menu);
            // 单价变化时要求用户重新确认，避免按旧价确认后以新价下单
            if (item.getAmount() == null || price.compareTo(item.getAmount()) != 0) {
                throw new OrderBusinessException(MessageConstant.PRODUCT_PRICE_CHANGED.formatted(item.getName()));
            }
            // 订单明细从购物车对象复制，确保明细单价和总价采用同一次查询结果。
            item.setAmount(price);
            subtotal = subtotal.add(price.multiply(BigDecimal.valueOf(item.getNumber())));
            packAmount = Math.addExact(packAmount, Math.multiplyExact(PACK_FEE_PER_ITEM, item.getNumber()));
        }
        order.setPackAmount(packAmount);
        order.setAmount(subtotal.add(DELIVERY_FEE).add(BigDecimal.valueOf(packAmount)));
    }

    /** 同一次请求只查一次菜品和一次套餐，重复规格共享查询结果。 */
    private record Menu(Map<Long, List<DishRow>> dishes, Map<Long, List<SetmealRow>> setmeals) {
    }

    /** 加载结算或重新加购所需的在售商品。 */
    private Menu loadMenu(List<ShoppingCart> cart) {
        List<Long> dishIds = cart.stream().map(ShoppingCart::getDishId)
                .filter(Objects::nonNull).distinct().toList();
        List<Long> setmealIds = cart.stream().map(ShoppingCart::getSetmealId)
                .filter(Objects::nonNull).distinct().toList();
        // 同一商品可能关联多行规格，按 ID 分组后可复用批量查询结果
        Map<Long, List<DishRow>> dishes = dishIds.isEmpty() ? Map.of()
                : checkoutMapper.dishesForShare(dishIds).stream().collect(Collectors.groupingBy(DishRow::id));
        Map<Long, List<SetmealRow>> setmeals = setmealIds.isEmpty() ? Map.of()
                : checkoutMapper.setmealsForShare(setmealIds).stream().collect(Collectors.groupingBy(SetmealRow::id));

        return new Menu(dishes, setmeals);
    }

    /** 校验商品类型、数量和规格，按当前菜单计算单价。 */
    private BigDecimal currentPrice(ShoppingCart item, Menu menu) {
        boolean isDish = item.getDishId() != null;
        boolean isSetmeal = item.getSetmealId() != null;
        // 每条记录必须且只能关联一种商品，两个 ID 同时存在或同时缺失均无效
        if (isDish == isSetmeal || item.getNumber() == null || item.getNumber() <= 0) {
            throw new OrderBusinessException(MessageConstant.SHOPPING_CART_ITEM_INVALID);
        }
        return isDish
                ? dishPrice(item, menu.dishes().get(item.getDishId()))
                : setmealPrice(item, menu.setmeals().get(item.getSetmealId()));
    }

    /**
     * 按口味组顺序校验所选口味，返回当前菜品单价
     * @param item 待结算的菜品条目
     * @param rows 该菜品的口味记录，停售或删除时为 null
     * @return 菜品单价
     */
    private BigDecimal dishPrice(ShoppingCart item, List<DishRow> rows) {
        if (rows == null) {
            throw new OrderBusinessException(MessageConstant.PRODUCT_UNAVAILABLE.formatted(item.getName()));
        }
        // 两端均按口味组顺序提交逗号分隔的选项。
        String[] selected = StringUtils.hasText(item.getDishFlavor())
                ? item.getDishFlavor().split(",", -1) : new String[0];
        int index = 0;
        for (DishRow row : rows) {
            if (row.flavorOptions() == null) {
                continue;
            }
            List<String> options;
            try {
                options = JSON.parseArray(row.flavorOptions(), String.class);
            } catch (JSONException ex) {
                throw new OrderBusinessException(MessageConstant.DISH_FLAVOR_CONFIG_ERROR.formatted(item.getName()));
            }
            if (options == null || options.isEmpty()) {
                continue;
            }
            if (index >= selected.length || !options.contains(selected[index])) {
                throw new OrderBusinessException(MessageConstant.DISH_FLAVOR_CHANGED.formatted(item.getName()));
            }
            index++;
        }
        // 商家删除口味组后，购物车中可能仍有多余的选项
        if (index != selected.length) {
            throw new OrderBusinessException(MessageConstant.DISH_FLAVOR_CHANGED.formatted(item.getName()));
        }
        return rows.getFirst().price();
    }

    /**
     * 校验套餐饮品并计算含加价的套餐单价
     * @param item 待结算的套餐条目
     * @param rows 该套餐的饮品记录，停售或删除时为 null
     * @return 套餐基础价与所选饮品加价之和
     */
    private BigDecimal setmealPrice(ShoppingCart item, List<SetmealRow> rows) {
        if (rows == null) {
            throw new OrderBusinessException(MessageConstant.PRODUCT_UNAVAILABLE.formatted(item.getName()));
        }
        BigDecimal price = rows.getFirst().price();
        // 当前套餐无饮品配置时，购物车中原有的饮品选择已失效
        if (rows.getFirst().drinkName() == null) {
            if (StringUtils.hasText(item.getDishFlavor())) {
                throw new OrderBusinessException(MessageConstant.SETMEAL_DRINK_UNAVAILABLE);
            }
            return price;
        }
        List<DrinkOption> options = rows.stream().map(SetmealRow::drink).toList();
        DrinkSelection selected = DrinkOption.availableSelection(options, item.getDishFlavor())
                .orElseThrow(() -> new OrderBusinessException(MessageConstant.SETMEAL_DRINK_UNAVAILABLE));
        item.setDishFlavor(selected.name());
        return price.add(selected.extraPrice());
    }
}

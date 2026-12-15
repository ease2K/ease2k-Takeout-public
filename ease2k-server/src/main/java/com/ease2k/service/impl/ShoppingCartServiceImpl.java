package com.ease2k.service.impl;

import com.ease2k.constant.MessageConstant;
import com.ease2k.constant.StatusConstant;
import com.ease2k.context.BaseContext;
import com.ease2k.dto.CartImportDTO;
import com.ease2k.dto.ShoppingCartDTO;
import com.ease2k.entity.Dish;
import com.ease2k.entity.ShoppingCart;
import com.ease2k.exception.ShoppingCartBusinessException;
import com.ease2k.mapper.DishMapper;
import com.ease2k.mapper.SetmealDrinkMapper;
import com.ease2k.mapper.SetmealDrinkMapper.DrinkOption;
import com.ease2k.mapper.SetmealDrinkMapper.DrinkSelection;
import com.ease2k.mapper.SetmealDrinkMapper.CartRow;
import com.ease2k.mapper.ShoppingCartMapper;
import com.ease2k.service.OrderPricingService;
import com.ease2k.service.ShoppingCartService;
import org.springframework.beans.BeanUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ShoppingCartServiceImpl implements ShoppingCartService {

    // 限制批量 SQL 规模和同规格目标份数，口味长度与数据库列一致。
    private static final int MAX_IMPORT_ITEMS = 100;
    private static final int MAX_IMPORT_QUANTITY = 9999;
    private static final int MAX_FLAVOR_LENGTH = 1024;

    // 必需依赖由构造器统一注入。
    private final ShoppingCartMapper shoppingCartMapper;
    private final OrderPricingService pricingService;

    private final DishMapper dishMapper;

    private final SetmealDrinkMapper setmealDrinkMapper;

    /**
     * 校验商品在售状态，按当前单价新增或合并购物车条目
     * @param shoppingCartDTO 商品 ID 和所选规格
     */
    @Override
    @Transactional
    public List<ShoppingCart> add(ShoppingCartDTO shoppingCartDTO) {
        ShoppingCart shoppingCart = buildShoppingCart(shoppingCartDTO);
        if (shoppingCart.getSetmealId() != null) {
            priceSetmeal(shoppingCart);
        } else {
            Dish dish = dishMapper.getById(shoppingCart.getDishId());
            if (dish == null) {
                throw new ShoppingCartBusinessException(MessageConstant.DISH_NOT_FOUND);
            }
            if (!StatusConstant.ENABLE.equals(dish.getStatus())) {
                throw new ShoppingCartBusinessException(MessageConstant.DISH_OFF_SALE);
            }
            shoppingCart.setName(dish.getName());
            shoppingCart.setImage(dish.getImage());
            shoppingCart.setAmount(dish.getPrice());
        }

        ShoppingCart cart = shoppingCartMapper.getForUpdate(shoppingCart);
        if (cart != null) {
            cart.setNumber(cart.getNumber() + 1);
            // 同一规格共用一条记录，加购时整行按当前单价计费
            cart.setAmount(shoppingCart.getAmount());
            shoppingCartMapper.updateNumberAndAmount(cart);
        } else {
            shoppingCart.setNumber(1);
            shoppingCart.setCreateTime(LocalDateTime.now());
            shoppingCartMapper.insert(shoppingCart);
        }
        // 已锁定目标行并完成写入，响应读取不再锁住该用户的全部购物车行。
        return shoppingCartMapper.listByUserId(shoppingCart.getUserId());
    }

    /** 同款商品按实际规格合并，空字符串与未选规格等价。 */
    private record Selection(Long dishId, Long setmealId, String flavor) {
        Selection(ShoppingCart item) {
            this(item.getDishId(), item.getSetmealId(),
                    item.getDishFlavor() == null || item.getDishFlavor().isBlank() ? null : item.getDishFlavor());
        }
    }

    /** 整批校验后只补差额，重试同一份购物袋不会重复累加。 */
    @Override
    @Transactional
    public List<ShoppingCart> importItems(List<CartImportDTO> items) {
        Long userId = BaseContext.requireCurrentId();
        // 在构建批量 SQL 前拒绝缺失或过大的列表。
        if (items == null || items.size() > MAX_IMPORT_ITEMS) {
            throw new ShoppingCartBusinessException(
                    MessageConstant.SHOPPING_CART_IMPORT_LIST_INVALID.formatted(MAX_IMPORT_ITEMS));
        }
        // 空列表只返回当前购物车，不需要写锁。
        if (items.isEmpty()) {
            return shoppingCartMapper.listByUserId(userId);
        }
        var requested = new ArrayList<ShoppingCart>(items.size());
        LocalDateTime now = LocalDateTime.now();
        for (CartImportDTO item : items) {
            if (item == null || item.quantity() == null || item.quantity() <= 0
                    || item.quantity() > MAX_IMPORT_QUANTITY
                    || (item.dishId() == null) == (item.setmealId() == null)
                    || (item.dishId() != null ? item.dishId() : item.setmealId()) <= 0
                    || flavorTooLong(item.dishFlavor())) {
                throw new ShoppingCartBusinessException(MessageConstant.SHOPPING_CART_ITEM_INVALID);
            }
            requested.add(ShoppingCart.builder().userId(userId).name("本机商品").createTime(now)
                    .dishId(item.dishId()).setmealId(item.setmealId()).dishFlavor(item.dishFlavor())
                    .number(item.quantity()).build());
        }

        List<ShoppingCart> current = shoppingCartMapper.listByUserIdForUpdate(userId);
        // 与下单保持相同的锁顺序，先锁购物车，再校验价格和规格。
        pricingService.refreshItems(requested);
        // 饮品顺序归一化后再次检查规格长度及合并数量。
        var targets = new LinkedHashMap<Selection, ShoppingCart>();
        for (ShoppingCart item : requested) {
            if (flavorTooLong(item.getDishFlavor())) {
                throw new ShoppingCartBusinessException(MessageConstant.SHOPPING_CART_ITEM_INVALID);
            }
            ShoppingCart previous = targets.putIfAbsent(new Selection(item), item);
            if (previous != null) {
                long total = (long) previous.getNumber() + item.getNumber();
                if (total > MAX_IMPORT_QUANTITY) {
                    throw new ShoppingCartBusinessException(MessageConstant.SHOPPING_CART_ITEM_INVALID);
                }
                previous.setNumber((int) total);
            }
        }

        // 历史订单可能拆成多行相同规格，只在第一行补齐缺少的数量。
        var existing = new HashMap<Selection, ShoppingCart>();
        var counts = new HashMap<Selection, Long>();
        for (ShoppingCart row : current) {
            Selection key = new Selection(row);
            existing.putIfAbsent(key, row);
            counts.merge(key, row.getNumber().longValue(), Long::sum);
        }
        var inserts = new ArrayList<ShoppingCart>();
        var updates = new ArrayList<ShoppingCart>();
        targets.forEach((key, item) -> {
            ShoppingCart row = existing.get(key);
            if (row == null) {
                inserts.add(item);
            } else if (counts.get(key) < item.getNumber()) {
                row.setNumber(item.getNumber() - (counts.get(key).intValue() - row.getNumber()));
                row.setAmount(item.getAmount());
                updates.add(row);
            }
        });
        if (!updates.isEmpty()) {
            shoppingCartMapper.updateBatch(userId, updates);
        }
        if (!inserts.isEmpty()) {
            shoppingCartMapper.insertBatch(inserts);
        }
        return shoppingCartMapper.listByUserIdForUpdate(userId);
    }

    /** 按字符数检查 utf8mb4 口味列，补充平面字符只计一次。 */
    private boolean flavorTooLong(String flavor) {
        return flavor != null && flavor.codePointCount(0, flavor.length()) > MAX_FLAVOR_LENGTH;
    }

    /** 单份加购按套餐当前的饮品配置计算价格。 */
    private void priceSetmeal(ShoppingCart cart) {
        List<CartRow> rows = setmealDrinkMapper.getCartRows(cart.getSetmealId());
        // MyBatis 列表查询无结果时返回空列表。
        if (rows.isEmpty()) {
            throw new ShoppingCartBusinessException(MessageConstant.SETMEAL_NOT_FOUND);
        }
        priceSetmealFromRows(cart, rows);
    }

    /** 根据一次 JOIN 查询的结果完成套餐状态、饮品可用性和价格校验。 */
    private void priceSetmealFromRows(ShoppingCart cart, List<CartRow> rows) {
        CartRow first = rows.getFirst();
        if (!StatusConstant.ENABLE.equals(first.setmealStatus())) {
            throw new ShoppingCartBusinessException(MessageConstant.SETMEAL_OFF_SALE);
        }
        List<DrinkOption> options = rows.stream()
                .filter(row -> row.drinkName() != null)
                .map(row -> new DrinkOption(row.setmealId(), row.drinkName(), row.extraPrice(),
                        Boolean.TRUE.equals(row.available()), row.drinkCount()))
                .toList();
        BigDecimal amount = first.setmealPrice();
        if (options.isEmpty()) {
            // 无饮品配置的套餐不保留请求中可能携带的旧口味。
            cart.setDishFlavor(null);
        } else {
            // 旧版小程序未提交规格时沿用套餐配置的默认饮品。
            DrinkSelection selected = DrinkOption.availableSelection(options, cart.getDishFlavor())
                    .orElseThrow(() -> new ShoppingCartBusinessException(MessageConstant.SETMEAL_DRINK_REQUIRED));
            cart.setDishFlavor(selected.name());
            amount = amount.add(selected.extraPrice());
        }
        cart.setName(first.setmealName());
        cart.setImage(first.setmealImage());
        cart.setAmount(amount);
    }

    /**
     * 减少购物车中一个商品
     * @param shoppingCartDTO
     */
    @Override
    @Transactional
    public List<ShoppingCart> sub(ShoppingCartDTO shoppingCartDTO) {
        ShoppingCart shoppingCart = buildShoppingCart(shoppingCartDTO);
        ShoppingCart cart = shoppingCartMapper.getForUpdate(shoppingCart);
        if (cart == null && shoppingCart.getSetmealId() != null
                && (shoppingCart.getDishFlavor() == null || shoppingCart.getDishFlavor().isBlank())) {
            List<DrinkOption> options = setmealDrinkMapper.list(List.of(shoppingCart.getSetmealId()));
            if (!options.isEmpty()) {
                shoppingCart.setDishFlavor(DrinkOption.defaultSelection(options));
                cart = shoppingCartMapper.getForUpdate(shoppingCart);
            }
        }
        if (cart != null) {
            // 最后一份直接删除，其他情况在目标行锁保护下减一。
            if (cart.getNumber() <= 1) {
                shoppingCartMapper.deleteById(cart.getId());
            } else {
                cart.setNumber(cart.getNumber() - 1);
                shoppingCartMapper.updateNumberById(cart);
            }
        }
        // 响应可读到本事务的修改，其他条目读取已提交的数据，不追加行锁。
        return shoppingCartMapper.listByUserId(shoppingCart.getUserId());
    }

    /** 使用当前登录用户构建唯一的菜品或套餐条目。 */
    private ShoppingCart buildShoppingCart(ShoppingCartDTO shoppingCartDTO) {
        Long userId = BaseContext.requireCurrentId();
        Long dishId = shoppingCartDTO.getDishId();
        Long setmealId = shoppingCartDTO.getSetmealId();
        if((dishId == null && setmealId == null) || (dishId != null && setmealId != null)) {
            throw new ShoppingCartBusinessException(MessageConstant.SHOPPING_CART_PRODUCT_ID_REQUIRED);
        }
        ShoppingCart shoppingCart = new ShoppingCart();
        BeanUtils.copyProperties(shoppingCartDTO, shoppingCart);
        shoppingCart.setUserId(userId);
        return shoppingCart;
    }

    /**
     * 查询当前用户的购物车
     */
    @Override
    public List<ShoppingCart> showShoppingCart() {
        Long userId = BaseContext.requireCurrentId();
        ShoppingCart shoppingCart = ShoppingCart.builder().userId(userId).build();
        return shoppingCartMapper.list(shoppingCart);
    }

    /**
     * 清空购物车
     */
    @Override
    public List<ShoppingCart> cleanShoppingCart() {
        Long userId = BaseContext.requireCurrentId();
        shoppingCartMapper.DeleteByUserId(userId);
        return List.of();
    }
}

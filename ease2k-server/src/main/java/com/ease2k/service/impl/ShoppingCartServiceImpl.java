package com.ease2k.service.impl;

import com.ease2k.constant.MessageConstant;
import com.ease2k.constant.StatusConstant;
import com.ease2k.context.BaseContext;
import com.ease2k.dto.ShoppingCartDTO;
import com.ease2k.entity.Dish;
import com.ease2k.entity.ShoppingCart;
import com.ease2k.exception.ShoppingCartBusinessException;
import com.ease2k.mapper.DishMapper;
import com.ease2k.mapper.SetmealDrinkMapper;
import com.ease2k.mapper.SetmealDrinkMapper.DrinkOption;
import com.ease2k.mapper.SetmealDrinkMapper.DrinkSelection;
import com.ease2k.mapper.SetmealMapper;
import com.ease2k.mapper.ShoppingCartMapper;
import com.ease2k.service.ShoppingCartService;
import com.ease2k.vo.SetmealVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Service
@Slf4j
public class ShoppingCartServiceImpl implements ShoppingCartService {

    @Autowired
    private ShoppingCartMapper shoppingCartMapper;

    @Autowired
    private DishMapper dishMapper;

    @Autowired
    private SetmealMapper setmealMapper;

    @Autowired
    private SetmealDrinkMapper setmealDrinkMapper;

    /**
     * 校验商品在售状态，按当前单价新增或合并购物车条目
     * @param shoppingCartDTO 商品 ID 和所选规格
     */
    @Override
    @Transactional
    public void add(ShoppingCartDTO shoppingCartDTO) {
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
    }

    private void priceSetmeal(ShoppingCart cart) {
        SetmealVO setmeal = setmealMapper.getById(cart.getSetmealId());
        if (setmeal == null) {
            throw new ShoppingCartBusinessException(MessageConstant.SETMEAL_NOT_FOUND);
        }
        // 套餐停售时在计算饮品加价前拒绝加购。
        if (!StatusConstant.ENABLE.equals(setmeal.getStatus())) {
            throw new ShoppingCartBusinessException(MessageConstant.SETMEAL_OFF_SALE);
        }

        List<DrinkOption> options = setmealDrinkMapper.list(List.of(cart.getSetmealId()));
        BigDecimal amount = setmeal.getPrice();
        if (options.isEmpty()) {
            cart.setDishFlavor(null);
        } else {
            // 旧版小程序未提交规格时使用套餐原配的饮品。
            DrinkSelection selected = DrinkOption.availableSelection(options, cart.getDishFlavor())
                    .orElseThrow(() -> new ShoppingCartBusinessException(MessageConstant.SETMEAL_DRINK_REQUIRED));
            cart.setDishFlavor(selected.name());
            amount = amount.add(selected.extraPrice());
        }
        cart.setName(setmeal.getName());
        cart.setImage(setmeal.getImage());
        cart.setAmount(amount);
    }

    /**
     * 减少购物车中一个商品
     * @param shoppingCartDTO
     */
    @Override
    @Transactional
    public void sub(ShoppingCartDTO shoppingCartDTO) {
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
        if(cart == null) {
            return;
        }
        //最后一份直接删除，其他情况数量减一
        if(cart.getNumber() <= 1) {
            shoppingCartMapper.deleteById(cart.getId());
        } else {
            cart.setNumber(cart.getNumber() - 1);
            shoppingCartMapper.updateNumberById(cart);
        }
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
    public void cleanShoppingCart() {
        Long userId = BaseContext.requireCurrentId();
        shoppingCartMapper.DeleteByUserId(userId);
    }
}

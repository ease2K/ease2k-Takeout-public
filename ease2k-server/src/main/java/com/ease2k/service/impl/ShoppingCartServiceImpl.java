package com.ease2k.service.impl;

import com.ease2k.constant.MessageConstant;
import com.ease2k.constant.StatusConstant;
import com.ease2k.context.BaseContext;
import com.ease2k.dto.ShoppingCartDTO;
import com.ease2k.entity.Dish;
import com.ease2k.entity.ShoppingCart;
import com.ease2k.exception.ShoppingCartBusinessException;
import com.ease2k.exception.UserNotLoginException;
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
     * 添加购物车
     * @param shoppingCartDTO
     */
    @Override
    @Transactional
    public void add(ShoppingCartDTO shoppingCartDTO) {
        //判断当前商品是否在购物车中存在
        ShoppingCart shoppingCart = buildShoppingCart(shoppingCartDTO);
        if (shoppingCart.getSetmealId() != null) {
            priceSetmeal(shoppingCart);
        }
        ShoppingCart cart = shoppingCartMapper.getForUpdate(shoppingCart);
        //若存在，数量+1
        if(cart != null) {
            cart.setNumber(cart.getNumber() + 1);
            shoppingCartMapper.updateNumberById(cart);
        } else {
            //若不存在，添加到购物车，数量默认1
            Long dishId = shoppingCart.getDishId();
            if(dishId != null) {
                Dish dish = dishMapper.getById(dishId);
                if (dish == null) {
                    throw new ShoppingCartBusinessException(MessageConstant.DISH_NOT_FOUND);
                }
                shoppingCart.setName(dish.getName());
                shoppingCart.setImage(dish.getImage());
                shoppingCart.setAmount(dish.getPrice());
            }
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
        if (!StatusConstant.ENABLE.equals(setmeal.getStatus())) {
            throw new ShoppingCartBusinessException("该套餐已停售");
        }

        List<DrinkOption> options = setmealDrinkMapper.list(List.of(cart.getSetmealId()));
        BigDecimal amount = setmeal.getPrice();
        if (options.isEmpty()) {
            cart.setDishFlavor(null);
        } else {
            // 旧版小程序未提交规格时使用套餐原配的饮品。
            DrinkSelection selected = DrinkOption.availableSelection(options, cart.getDishFlavor())
                    .orElseThrow(() -> new ShoppingCartBusinessException("请选择在售的套餐饮品"));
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

    private ShoppingCart buildShoppingCart(ShoppingCartDTO shoppingCartDTO) {
        Long userId = BaseContext.getCurrentId();
        if(userId == null) {
            throw new UserNotLoginException(MessageConstant.USER_NOT_LOGIN);
        }
        Long dishId = shoppingCartDTO.getDishId();
        Long setmealId = shoppingCartDTO.getSetmealId();
        if((dishId == null && setmealId == null) || (dishId != null && setmealId != null)) {
            throw new ShoppingCartBusinessException("请填写一个菜品 ID 或套餐 ID");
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
        Long userId = BaseContext.getCurrentId();
        if (userId == null) {
            throw new UserNotLoginException(MessageConstant.USER_NOT_LOGIN);
        }
        ShoppingCart shoppingCart = ShoppingCart.builder().userId(userId).build();
        return shoppingCartMapper.list(shoppingCart);
    }

    /**
     * 清空购物车
     */
    @Override
    public void cleanShoppingCart() {
        Long userId = BaseContext.getCurrentId();
        if (userId == null) {
            throw new UserNotLoginException(MessageConstant.USER_NOT_LOGIN);
        }
        shoppingCartMapper.DeleteByUserId(userId);
    }
}

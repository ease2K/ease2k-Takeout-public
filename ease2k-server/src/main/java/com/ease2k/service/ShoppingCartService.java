package com.ease2k.service;

import com.ease2k.dto.CartImportDTO;
import com.ease2k.dto.ShoppingCartDTO;
import com.ease2k.entity.ShoppingCart;

import java.util.List;

public interface ShoppingCartService {

    /** 批量补齐本机购物袋中的商品数量。 */
    List<ShoppingCart> importItems(List<CartImportDTO> items);

    /**
     * 添加购物车
     * @param shoppingCartDTO
     */
    List<ShoppingCart> add(ShoppingCartDTO shoppingCartDTO);

    /**
     * 减少购物车中一个商品
     * @param shoppingCartDTO
     */
    List<ShoppingCart> sub(ShoppingCartDTO shoppingCartDTO);

    /**
     * 查询当前用户的购物车
     */
    List<ShoppingCart> showShoppingCart();

    /**
     * 清空购物车
     */
    List<ShoppingCart> cleanShoppingCart();
}

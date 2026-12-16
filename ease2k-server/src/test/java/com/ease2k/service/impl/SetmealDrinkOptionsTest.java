package com.ease2k.service.impl;

import com.ease2k.messaging.OrderMessages;

import com.ease2k.constant.StatusConstant;
import com.ease2k.context.BaseContext;
import com.ease2k.service.OrderQueryService;
import com.ease2k.service.OrderPricingService;
import com.ease2k.dto.OrdersSubmitDTO;
import com.ease2k.dto.ShoppingCartDTO;
import com.ease2k.entity.AddressBook;
import com.ease2k.entity.OrderDetail;
import com.ease2k.entity.Orders;
import com.ease2k.entity.ShoppingCart;
import com.ease2k.exception.OrderBusinessException;
import com.ease2k.exception.ShoppingCartBusinessException;
import com.ease2k.mapper.AddressBookMapper;
import com.ease2k.mapper.CheckoutMapper;
import com.ease2k.mapper.CheckoutMapper.SetmealRow;
import com.ease2k.mapper.OrderDetailMapper;
import com.ease2k.mapper.OrderMapper;
import com.ease2k.mapper.SetmealDrinkMapper;
import com.ease2k.mapper.SetmealDrinkMapper.CartRow;
import com.ease2k.mapper.ShoppingCartMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SetmealDrinkOptionsTest {
    private static final long USER_ID = 7L;
    private static final long SETMEAL_ID = 101L;
    private static final long ADDRESS_ID = 2L;
    private static final long CART_ID = 42L;
    private static final BigDecimal BASE_PRICE = new BigDecimal("29.90");
    private static final String MEDIUM_COLA = "可口可乐（中杯）";
    private static final String LARGE_COLA = "可口可乐（大杯）";
    private static final String MEDIUM_SPRITE = "雪碧（中杯）";
    private static final String LARGE_SPRITE = "雪碧（大杯）";

    @Mock private CheckoutMapper checkoutMapper;
    @Mock private SetmealDrinkMapper setmealDrinkMapper;
    @Mock private ShoppingCartMapper shoppingCartMapper;
    @Mock private AddressBookMapper addressBookMapper;
    @Mock private OrderMapper orderMapper;
    @Mock private OrderDetailMapper orderDetailMapper;
    @InjectMocks private ShoppingCartServiceImpl shoppingCartService;
    private OrderServiceImpl orderService;

    /** 使用真实的业务组件，只模拟外部依赖。 */
    @BeforeEach
    void prepareOrderService() {
        orderService = new OrderServiceImpl(orderMapper, orderDetailMapper, addressBookMapper, shoppingCartMapper,
                new OrderMessages(event -> {}, java.util.Optional.empty()), org.mockito.Mockito.mock(com.ease2k.messaging.OrderEventService.class), null, new OrderPricingService(checkoutMapper),
                new OrderQueryService(orderMapper, orderDetailMapper), null);
    }


    @BeforeEach
    void setUser() {
        BaseContext.setCurrentId(USER_ID);
    }

    @AfterEach
    void clearUser() {
        BaseContext.removeCurrentId();
    }

    @ParameterizedTest
    @CsvSource({MEDIUM_COLA + ",29.90", LARGE_COLA + ",32.90", MEDIUM_SPRITE + ",29.90", LARGE_SPRITE + ",32.90"})
    void addsEachDrinkAtItsConfiguredPrice(String drink, BigDecimal price) {
        stubMenu(true);

        shoppingCartService.add(cartRequest(drink));

        verify(shoppingCartMapper).getForUpdate(argThat(item -> drink.equals(item.getDishFlavor())));
        verify(shoppingCartMapper).insert(argThat(item -> drink.equals(item.getDishFlavor())
                && price.compareTo(item.getAmount()) == 0));
        verify(setmealDrinkMapper).getCartRows(SETMEAL_ID);
        verify(setmealDrinkMapper, never()).list(any());
        verify(shoppingCartMapper).listByUserId(USER_ID);
        verify(shoppingCartMapper, never()).listByUserIdForUpdate(USER_ID);
    }

    @Test
    void sortsTwoDifferentDrinksAndAddsBothSurcharges() {
        stubOptions(true, 2);

        shoppingCartService.add(cartRequest(LARGE_SPRITE + "、" + LARGE_COLA));

        String drinks = LARGE_COLA + "、" + LARGE_SPRITE;
        verify(shoppingCartMapper).getForUpdate(argThat(item -> drinks.equals(item.getDishFlavor())));
        verify(shoppingCartMapper).insert(argThat(item -> drinks.equals(item.getDishFlavor())
                && item.getAmount().compareTo(new BigDecimal("35.90")) == 0));
    }

    @Test
    void requiresBothDrinksToBeAvailableAndKeepsLegacyDefault() {
        stubOptions(false, 2);

        assertThatThrownBy(() -> shoppingCartService.add(cartRequest(LARGE_COLA)))
                .isInstanceOf(ShoppingCartBusinessException.class);
        assertThatThrownBy(() -> shoppingCartService.add(cartRequest(LARGE_COLA + "、" + LARGE_SPRITE)))
                .isInstanceOf(ShoppingCartBusinessException.class);
        shoppingCartService.add(cartRequest(null));

        verify(shoppingCartMapper).insert(argThat(item -> (MEDIUM_COLA + "、" + MEDIUM_COLA).equals(item.getDishFlavor())
                && item.getAmount().compareTo(BASE_PRICE) == 0));
    }

    @Test
    void addsSetmealWithoutDrinkOptionsAndClearsRequestedFlavor() {
        when(setmealDrinkMapper.getCartRows(SETMEAL_ID)).thenReturn(List.of(
                new CartRow(SETMEAL_ID, "无饮品套餐", BASE_PRICE, StatusConstant.ENABLE,
                        "image", null, null, false, 1)));

        shoppingCartService.add(cartRequest(LARGE_COLA));

        verify(shoppingCartMapper).insert(argThat(item -> item.getDishFlavor() == null
                && item.getAmount().compareTo(BASE_PRICE) == 0));
    }

    @Test
    void rejectsUnavailableDrinkAndCanRemoveItsExistingCartLine() {
        stubMenu(false);

        assertThatThrownBy(() -> shoppingCartService.add(cartRequest(LARGE_SPRITE)))
                .isInstanceOf(ShoppingCartBusinessException.class);
        when(shoppingCartMapper.getForUpdate(argThat(item -> LARGE_SPRITE.equals(item.getDishFlavor()))))
                .thenReturn(ShoppingCart.builder().id(42L).number(1).build());

        shoppingCartService.sub(cartRequest(LARGE_SPRITE));

        verify(shoppingCartMapper, never()).insert(any());
        verify(shoppingCartMapper).deleteById(42L);
    }

    /** 两份套餐分别计入饮品加价，订单及明细写入后再清理购物车。 */
    @Test
    void pricesSelectedDrinkFromMenuAndClearsTheOrderedCart() {
        stubOrderCart(true);
        OrdersSubmitDTO request = orderRequest();
        request.setAmount(BigDecimal.ONE);

        assertThat(orderService.submitOrder(request).getOrderAmount()).isEqualByComparingTo("73.80");
        InOrder writes = inOrder(orderMapper, orderDetailMapper, shoppingCartMapper);
        writes.verify(orderMapper).insert(argThat(order -> order.getPackAmount() == 2));
        writes.verify(orderDetailMapper).insertBatch(argThat(details -> details.size() == 1
                && LARGE_SPRITE.equals(details.getFirst().getDishFlavor())
                && details.getFirst().getAmount().compareTo(new BigDecimal("32.90")) == 0));
        writes.verify(shoppingCartMapper).deleteByUserIdAndIds(USER_ID, List.of(CART_ID));
    }

    /** 加购后饮品停售时，结算应在创建订单前终止。 */
    @Test
    void rejectsAnOrderWhenItsSelectedDrinkSellsOut() {
        stubOrderCart(false);

        assertThatThrownBy(() -> orderService.submitOrder(orderRequest()))
                .isInstanceOf(OrderBusinessException.class).hasMessageContaining("饮品已不可用");
        verify(orderMapper, never()).insert(any());
    }

    @Test
    void repeatOrderKeepsTheLargeDrinkAndItsCurrentSurcharge() {
        // 历史订单的饮品按当前套餐价格和加价重新计算。
        when(checkoutMapper.setmealsForShare(List.of(SETMEAL_ID))).thenReturn(List.of(
                new SetmealRow(SETMEAL_ID, BASE_PRICE, LARGE_COLA, new BigDecimal("3.00"), true, 1,
                        "当前套餐", "image")));
        Orders order = new Orders();
        order.setId(11L);
        when(orderMapper.findByIdAndUser(11L, USER_ID, false)).thenReturn(order);
        OrderDetail detail = new OrderDetail();
        detail.setSetmealId(SETMEAL_ID);
        detail.setDishFlavor(LARGE_COLA);
        detail.setNumber(2);
        when(orderDetailMapper.listByOrderIds(List.of(11L))).thenReturn(List.of(detail));

        orderService.repeatOrder(11L);

        verify(shoppingCartMapper).insertBatch(argThat(items -> items.size() == 1
                && LARGE_COLA.equals(items.getFirst().getDishFlavor())
                && items.getFirst().getNumber() == 2
                && items.getFirst().getAmount().compareTo(new BigDecimal("32.90")) == 0));
    }

    /** 重复规格只查询一次，原规格失效时不覆盖现有购物袋。 */
    @Test
    void repeatOrderPreservesCartWhenAnOptionDisappears() {
        Orders order = Orders.builder().id(11L).build();
        when(orderMapper.findByIdAndUser(11L, USER_ID, false)).thenReturn(order);
        OrderDetail first = new OrderDetail();
        first.setSetmealId(SETMEAL_ID);
        first.setDishFlavor(LARGE_COLA);
        first.setNumber(1);
        OrderDetail second = new OrderDetail();
        second.setSetmealId(SETMEAL_ID);
        second.setDishFlavor(LARGE_SPRITE);
        second.setNumber(1);
        when(orderDetailMapper.listByOrderIds(List.of(11L))).thenReturn(List.of(first, second));
        when(checkoutMapper.setmealsForShare(List.of(SETMEAL_ID))).thenReturn(List.of(
                new SetmealRow(SETMEAL_ID, BASE_PRICE, LARGE_COLA, BigDecimal.ZERO, true, 1, "套餐", "image")));

        assertThatThrownBy(() -> orderService.repeatOrder(11L))
                .isInstanceOf(OrderBusinessException.class).hasMessageContaining("饮品已不可用");
        verify(checkoutMapper).setmealsForShare(List.of(SETMEAL_ID));
        verify(shoppingCartMapper, never()).DeleteByUserId(USER_ID);
        verify(shoppingCartMapper, never()).insertBatch(any());
    }

    private void stubMenu(boolean spriteAvailable) {
        stubOptions(spriteAvailable, 1);
    }

    private void stubOptions(boolean spriteAvailable, int drinkCount) {
        var surcharge = new BigDecimal("3.00");
        when(setmealDrinkMapper.getCartRows(SETMEAL_ID)).thenReturn(List.of(
                cartRow(MEDIUM_COLA, BigDecimal.ZERO, true, drinkCount),
                cartRow(LARGE_COLA, surcharge, true, drinkCount),
                cartRow(MEDIUM_SPRITE, BigDecimal.ZERO, spriteAvailable, drinkCount),
                cartRow(LARGE_SPRITE, surcharge, spriteAvailable, drinkCount)));
    }

    private CartRow cartRow(String drink, BigDecimal extraPrice, boolean available, int drinkCount) {
        return new CartRow(SETMEAL_ID, "巨无霸三件套", BASE_PRICE, StatusConstant.ENABLE,
                "image", drink, extraPrice, available, drinkCount);
    }

    /**
     * 模拟已选大杯雪碧的购物车和结算时的菜单
     * @param spriteAvailable 结算时大杯雪碧是否在售
     */
    private void stubOrderCart(boolean spriteAvailable) {
        when(checkoutMapper.setmealsForShare(List.of(SETMEAL_ID))).thenReturn(List.of(
                new SetmealRow(SETMEAL_ID, BASE_PRICE, LARGE_SPRITE, new BigDecimal("3.00"), spriteAvailable, 1, "当前商品", "image")));
        AddressBook address = new AddressBook();
        address.setId(ADDRESS_ID);
        when(addressBookMapper.getById(ADDRESS_ID, USER_ID)).thenReturn(address);
        when(shoppingCartMapper.listByUserIdForUpdate(USER_ID)).thenReturn(List.of(
                ShoppingCart.builder().id(CART_ID).setmealId(SETMEAL_ID).dishFlavor(LARGE_SPRITE)
                        .number(2).amount(new BigDecimal("32.90")).build()));
    }

    private ShoppingCartDTO cartRequest(String drink) {
        ShoppingCartDTO request = new ShoppingCartDTO();
        request.setSetmealId(SETMEAL_ID);
        request.setDishFlavor(drink);
        return request;
    }

    private OrdersSubmitDTO orderRequest() {
        OrdersSubmitDTO request = new OrdersSubmitDTO();
        request.setAddressBookId(ADDRESS_ID);
        request.setPackAmount(2);
        request.setTablewareNumber(0);
        return request;
    }
}

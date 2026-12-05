package com.ease2k.service.impl;

import com.ease2k.context.BaseContext;
import com.ease2k.dto.OrdersSubmitDTO;
import com.ease2k.dto.ShoppingCartDTO;
import com.ease2k.entity.AddressBook;
import com.ease2k.entity.OrderDetail;
import com.ease2k.entity.Orders;
import com.ease2k.entity.ShoppingCart;
import com.ease2k.exception.OrderBusinessException;
import com.ease2k.exception.ShoppingCartBusinessException;
import com.ease2k.mapper.AddressBookMapper;
import com.ease2k.mapper.OrderDetailMapper;
import com.ease2k.mapper.OrderMapper;
import com.ease2k.mapper.SetmealDrinkMapper;
import com.ease2k.mapper.SetmealDrinkMapper.DrinkOption;
import com.ease2k.mapper.SetmealMapper;
import com.ease2k.mapper.ShoppingCartMapper;
import com.ease2k.vo.SetmealVO;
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

    @Mock private SetmealMapper setmealMapper;
    @Mock private SetmealDrinkMapper setmealDrinkMapper;
    @Mock private ShoppingCartMapper shoppingCartMapper;
    @Mock private AddressBookMapper addressBookMapper;
    @Mock private OrderMapper orderMapper;
    @Mock private OrderDetailMapper orderDetailMapper;
    @InjectMocks private ShoppingCartServiceImpl shoppingCartService;
    @InjectMocks private OrderServiceImpl orderService;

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
    }

    @Test
    void sortsTwoDifferentDrinksAndAddsBothSurcharges() {
        stubSetmeal();
        stubOptions(true, 2);

        shoppingCartService.add(cartRequest(LARGE_SPRITE + "、" + LARGE_COLA));

        String drinks = LARGE_COLA + "、" + LARGE_SPRITE;
        verify(shoppingCartMapper).getForUpdate(argThat(item -> drinks.equals(item.getDishFlavor())));
        verify(shoppingCartMapper).insert(argThat(item -> drinks.equals(item.getDishFlavor())
                && item.getAmount().compareTo(new BigDecimal("35.90")) == 0));
    }

    @Test
    void requiresBothDrinksToBeAvailableAndKeepsLegacyDefault() {
        stubSetmeal();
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

    @Test
    void storesSelectedDrinkUsesCartPricesAndClearsTheOrderedCart() {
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

    @Test
    void rejectsAnOrderWhenItsSelectedDrinkSellsOut() {
        stubOrderCart(false);

        assertThatThrownBy(() -> orderService.submitOrder(orderRequest()))
                .isInstanceOf(OrderBusinessException.class).hasMessageContaining("饮品已不可用");
        verify(orderMapper, never()).insert(any());
    }

    @Test
    void repeatOrderKeepsTheLargeDrinkAndItsCurrentSurcharge() {
        stubMenu(true);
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

    private void stubMenu(boolean spriteAvailable) {
        stubSetmeal();
        stubOptions(spriteAvailable, 1);
    }

    private void stubSetmeal() {
        when(setmealMapper.getById(SETMEAL_ID)).thenReturn(SetmealVO.builder()
                .name("巨无霸三件套").status(1).price(BASE_PRICE).build());
    }

    private void stubOptions(boolean spriteAvailable, int drinkCount) {
        var surcharge = new BigDecimal("3.00");
        when(setmealDrinkMapper.list(List.of(SETMEAL_ID))).thenReturn(List.of(
                new DrinkOption(SETMEAL_ID, MEDIUM_COLA, BigDecimal.ZERO, true, drinkCount),
                new DrinkOption(SETMEAL_ID, LARGE_COLA, surcharge, true, drinkCount),
                new DrinkOption(SETMEAL_ID, MEDIUM_SPRITE, BigDecimal.ZERO, spriteAvailable, drinkCount),
                new DrinkOption(SETMEAL_ID, LARGE_SPRITE, surcharge, spriteAvailable, drinkCount)));
    }

    private void stubOrderCart(boolean spriteAvailable) {
        stubOptions(spriteAvailable, 1);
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

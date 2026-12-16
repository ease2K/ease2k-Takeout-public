package com.ease2k.service.impl;

import com.ease2k.messaging.OrderMessages;

import com.ease2k.constant.MessageConstant;
import com.ease2k.constant.StatusConstant;
import com.ease2k.context.BaseContext;
import com.ease2k.service.OrderQueryService;
import com.ease2k.service.OrderPricingService;
import com.ease2k.dto.OrdersSubmitDTO;
import com.ease2k.dto.ShoppingCartDTO;
import com.ease2k.dto.UserLoginDTO;
import com.ease2k.entity.AddressBook;
import com.ease2k.entity.Dish;
import com.ease2k.entity.OrderDetail;
import com.ease2k.entity.Orders;
import com.ease2k.vo.OrderVO;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import com.ease2k.entity.ShoppingCart;
import com.ease2k.exception.LoginFailedException;
import com.ease2k.exception.OrderBusinessException;
import com.ease2k.exception.ShoppingCartBusinessException;
import com.ease2k.exception.UserNotLoginException;
import com.ease2k.mapper.AddressBookMapper;
import com.ease2k.mapper.CheckoutMapper;
import com.ease2k.mapper.CheckoutMapper.DishRow;
import com.ease2k.mapper.CheckoutMapper.SetmealRow;
import com.ease2k.mapper.DishMapper;
import com.ease2k.mapper.OrderDetailMapper;
import com.ease2k.mapper.OrderMapper;
import com.ease2k.mapper.SetmealDrinkMapper;
import com.ease2k.mapper.ShoppingCartMapper;
import com.ease2k.mapper.UserMapper;
import com.ease2k.properties.WeChatProperties;
import com.ease2k.utils.HttpClientUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ServiceExceptionHandlingTest {

    private static final long USER_ID = 12L;
    private static final long ADDRESS_ID = 34L;
    private static final long PRODUCT_ID = 56L;

    @Mock
    private AddressBookMapper addressBookMapper;
    @Mock
    private ShoppingCartMapper shoppingCartMapper;
    @Mock
    private OrderMapper orderMapper;
    @Mock
    private OrderDetailMapper orderDetailMapper;
    @Mock
    private CheckoutMapper checkoutMapper;
    @Mock
    private DishMapper dishMapper;
    @Mock
    private SetmealDrinkMapper setmealDrinkMapper;
    @Mock
    private UserMapper userMapper;
    @Mock
    private WeChatProperties weChatProperties;
    private OrderServiceImpl orderService;

    @InjectMocks
    private ShoppingCartServiceImpl shoppingCartService;
    @InjectMocks
    private UserServiceImpl userService;

    /** 使用真实的业务组件，只模拟外部依赖。 */
    @BeforeEach
    void prepareOrderService() {
        orderService = new OrderServiceImpl(orderMapper, orderDetailMapper, addressBookMapper, shoppingCartMapper,
                new OrderMessages(event -> {}, java.util.Optional.empty()), org.mockito.Mockito.mock(com.ease2k.messaging.OrderEventService.class), null, new OrderPricingService(checkoutMapper),
                new OrderQueryService(orderMapper, orderDetailMapper), null);
    }

    @AfterEach
    void clearCurrentUser() {
        BaseContext.removeCurrentId();
    }

    /** 拆分后仍按用户查询，空明细不丢订单，非空明细按 ID 匹配。 */
    @Test
    void loadsDetailsOnceForTheCurrentUsersPage() {
        BaseContext.setCurrentId(USER_ID);
        Page<Orders> page = new Page<>(1, 10);
        page.add(Orders.builder().id(2L).build());
        page.add(Orders.builder().id(1L).build());
        page.setTotal(2);
        OrderDetail detail = new OrderDetail();
        detail.setOrderId(1L);
        when(orderMapper.pageByUser(USER_ID, null)).thenReturn(page);
        when(orderDetailMapper.listByOrderIds(List.of(2L, 1L))).thenReturn(List.of(detail));
        try {
            var result = orderService.historyOrders(1, 10, null);
            assertThat(result.getTotal()).isEqualTo(2);
            assertThat(((OrderVO) result.getRecords().get(0)).getOrderDetailList()).isEmpty();
            assertThat(((OrderVO) result.getRecords().get(1)).getOrderDetailList()).containsExactly(detail);
            verify(orderDetailMapper).listByOrderIds(List.of(2L, 1L));
        } finally {
            // 模拟 Mapper 跳过了 PageHelper 的拦截器，需清理分页上下文。
            PageHelper.clearPage();
        }
    }

    /** 无效地址 ID 在访问数据库之前被拒绝。 */
    @Test
    void rejectsInvalidAddressBeforeLookup() {
        BaseContext.setCurrentId(USER_ID);
        OrdersSubmitDTO request = orderRequest();
        request.setAddressBookId(0L);
        assertThatThrownBy(() -> orderService.submitOrder(request))
                .isInstanceOf(OrderBusinessException.class).hasMessage(MessageConstant.ADDRESS_BOOK_IS_NULL);
        verifyNoInteractions(addressBookMapper, shoppingCartMapper);
    }

    @Test
    void rejectsOrdersWithoutACurrentUser() {
        assertThatThrownBy(() -> orderService.submitOrder(orderRequest()))
                .isInstanceOf(UserNotLoginException.class).hasMessage(MessageConstant.USER_NOT_LOGIN);
        verifyNoInteractions(addressBookMapper, shoppingCartMapper);
    }

    @Test
    void rejectsOrdersWhenTheAddressIsUnavailableToTheCurrentUser() {
        BaseContext.setCurrentId(USER_ID);
        when(addressBookMapper.getById(ADDRESS_ID, USER_ID)).thenReturn(null);

        assertThatThrownBy(() -> orderService.submitOrder(orderRequest()))
                .isInstanceOf(OrderBusinessException.class).hasMessage(MessageConstant.ADDRESS_BOOK_IS_NULL);
        verifyNoInteractions(shoppingCartMapper);
    }

    @Test
    void rejectsOrdersWhenTheCurrentUsersCartIsEmpty() {
        stubOrderAddress();
        when(shoppingCartMapper.listByUserIdForUpdate(USER_ID)).thenReturn(List.of());

        assertThatThrownBy(() -> orderService.submitOrder(orderRequest()))
                .isInstanceOf(OrderBusinessException.class).hasMessage(MessageConstant.SHOPPING_CART_IS_NULL);
    }

    /** 明细写入失败时，验证服务不会调用购物车删除方法。 */
    @Test
    void keepsTheCartWhenOrderDetailsCannotBeSaved() {
        stubOrderAddress();
        when(shoppingCartMapper.listByUserIdForUpdate(USER_ID)).thenReturn(List.of(
                dishLine()));
        when(checkoutMapper.dishesForShare(List.of(PRODUCT_ID))).thenReturn(List.of(
                new DishRow(PRODUCT_ID, BigDecimal.TEN, null, "当前商品", "image")));
        doThrow(new DataIntegrityViolationException("无法写入订单明细"))
                .when(orderDetailMapper).insertBatch(any());

        assertThatThrownBy(() -> orderService.submitOrder(orderRequest()))
                .isInstanceOf(DataIntegrityViolationException.class);
        verify(orderMapper).insert(any());
        verify(shoppingCartMapper, never()).deleteByUserIdAndIds(any(), any());
    }

    /** 构造两份单价 10 元的菜品条目。 */
    private ShoppingCart dishLine() {
        return ShoppingCart.builder().id(1L).dishId(PRODUCT_ID).name("汉堡")
                .number(2).amount(BigDecimal.TEN).build();
    }

    /** 构造一份未选饮品的套餐条目。 */
    private ShoppingCart setmealLine() {
        return ShoppingCart.builder().id(2L).setmealId(88L).name("套餐")
                .number(1).amount(new BigDecimal("21.50")).build();
    }

    /** 模拟下单时查询到的用户地址和已锁定的购物车条目。 */
    private void stubCart(ShoppingCart... lines) {
        stubOrderAddress();
        when(shoppingCartMapper.listByUserIdForUpdate(USER_ID)).thenReturn(List.of(lines));
    }

    /** 客户端传入错误费用时，两份单价 10 元的菜品加打包费和配送费共 28 元。 */
    @Test
    void calculatesDishOnlyOrderWithoutTrustingClientFees() {
        stubCart(dishLine());
        when(checkoutMapper.dishesForShare(List.of(PRODUCT_ID))).thenReturn(List.of(
                new DishRow(PRODUCT_ID, new BigDecimal("10.00"), null, "当前商品", "image")));
        OrdersSubmitDTO request = orderRequest();
        request.setAmount(BigDecimal.ONE);
        request.setPackAmount(99);

        assertThat(orderService.submitOrder(request).getOrderAmount()).isEqualByComparingTo("28.00");
        verify(orderMapper).insert(argThat(order -> order.getPackAmount() == 2
                && order.getAmount().compareTo(new BigDecimal("28")) == 0));
        verify(checkoutMapper, never()).setmealsForShare(any());
    }

    /** 多个口味组共用同一菜品单价，混合下单只收一次配送费。 */
    @Test
    void pricesPlainSetmealAndFlavoredDishWithOneDeliveryFee() {
        ShoppingCart dish = dishLine();
        dish.setDishFlavor("微辣,少盐");
        stubCart(dish, setmealLine());
        when(checkoutMapper.dishesForShare(List.of(PRODUCT_ID))).thenReturn(List.of(
                new DishRow(PRODUCT_ID, BigDecimal.TEN, "[\"微辣\",\"中辣\"]", "当前商品", "image"),
                new DishRow(PRODUCT_ID, BigDecimal.TEN, "[\"少盐\"]", "当前商品", "image")));
        when(checkoutMapper.setmealsForShare(List.of(88L))).thenReturn(List.of(
                new SetmealRow(88L, new BigDecimal("21.50"), null, null, false, 1, "当前商品", "image")));

        assertThat(orderService.submitOrder(orderRequest()).getOrderAmount()).isEqualByComparingTo("50.50");
    }

    /** 在售列表缺少购物车中的菜品时拒绝下单。 */
    @Test
    void rejectsUnavailableDishAtCheckout() {
        stubCart(dishLine());
        assertRejected("停售");
    }

    /** 在售列表缺少购物车中的套餐时拒绝下单。 */
    @Test
    void rejectsUnavailableSetmealAtCheckout() {
        stubCart(setmealLine());
        assertRejected("停售");
    }

    /** 菜单单价高于购物车单价时，要求用户重新确认。 */
    @Test
    void requiresConfirmationAfterPriceChange() {
        stubCart(dishLine());
        when(checkoutMapper.dishesForShare(List.of(PRODUCT_ID))).thenReturn(List.of(
                new DishRow(PRODUCT_ID, BigDecimal.valueOf(11), null, "当前商品", "image")));
        assertRejected("价格已变化");
    }

    /** 原选口味已移除时拒绝使用旧规格下单。 */
    @Test
    void rejectsRemovedDishFlavor() {
        ShoppingCart dish = dishLine();
        dish.setDishFlavor("微辣");
        stubCart(dish);
        when(checkoutMapper.dishesForShare(List.of(PRODUCT_ID))).thenReturn(List.of(
                new DishRow(PRODUCT_ID, BigDecimal.TEN, "[\"中辣\"]", "当前商品", "image")));
        assertRejected("口味已变化");
    }

    /** 验证结算失败时的提示，并确认未写入订单或清理购物车。 */
    private void assertRejected(String message) {
        assertThatThrownBy(() -> orderService.submitOrder(orderRequest()))
                .isInstanceOf(OrderBusinessException.class).hasMessageContaining(message);
        verifyNoInteractions(orderMapper, orderDetailMapper);
        verify(shoppingCartMapper, never()).deleteByUserIdAndIds(any(), any());
    }

    /** 在售菜品再次加购同一规格时，整行使用最新单价。 */
    @Test
    void refreshesTheUnitPriceWhenAddingAnotherServing() {
        BaseContext.setCurrentId(USER_ID);
        ShoppingCartDTO request = new ShoppingCartDTO();
        request.setDishId(PRODUCT_ID);
        BigDecimal newPrice = new BigDecimal("11.50");
        when(dishMapper.getById(PRODUCT_ID)).thenReturn(Dish.builder().status(StatusConstant.ENABLE).price(newPrice).build());
        when(shoppingCartMapper.getForUpdate(any())).thenReturn(dishLine());

        shoppingCartService.add(request);

        verify(shoppingCartMapper).updateNumberAndAmount(argThat(line ->
                line.getNumber() == 3 && newPrice.equals(line.getAmount())));
    }

    /** 菜品停售后，应在访问购物车之前拒绝加购。 */
    @Test
    void refusesToIncrementAnOffSaleDish() {
        BaseContext.setCurrentId(USER_ID);
        ShoppingCartDTO request = new ShoppingCartDTO();
        request.setDishId(PRODUCT_ID);
        when(dishMapper.getById(PRODUCT_ID)).thenReturn(Dish.builder().status(StatusConstant.DISABLE).build());

        assertThatThrownBy(() -> shoppingCartService.add(request))
                .isInstanceOf(ShoppingCartBusinessException.class).hasMessageContaining("停售");
        verifyNoInteractions(shoppingCartMapper);
    }

    @Test
    void rejectsAddingAMissingDishOrSetmeal() {
        BaseContext.setCurrentId(USER_ID);
        ShoppingCartDTO dish = new ShoppingCartDTO();
        dish.setDishId(PRODUCT_ID);
        ShoppingCartDTO setmeal = new ShoppingCartDTO();
        setmeal.setSetmealId(PRODUCT_ID);

        assertThatThrownBy(() -> shoppingCartService.add(dish))
                .isInstanceOf(ShoppingCartBusinessException.class).hasMessage(MessageConstant.DISH_NOT_FOUND);
        assertThatThrownBy(() -> shoppingCartService.add(setmeal))
                .isInstanceOf(ShoppingCartBusinessException.class).hasMessage(MessageConstant.SETMEAL_NOT_FOUND);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "{", "{\"errcode\":40029}"})
    void reportsInvalidWeChatResponsesAsLoginFailures(String response) {
        try (MockedStatic<HttpClientUtil> http = mockStatic(HttpClientUtil.class)) {
            http.when(() -> HttpClientUtil.doGet(eq(UserServiceImpl.WECHAT_LOGIN), anyMap())).thenReturn(response);

            assertThatThrownBy(() -> userService.wxLogin(loginRequest()))
                    .isInstanceOf(LoginFailedException.class).hasMessage(MessageConstant.LOGIN_FAILED);
            verifyNoInteractions(userMapper);
        }
    }

    @Test
    void reportsWeChatCommunicationErrorsAsLoginFailures() {
        try (MockedStatic<HttpClientUtil> http = mockStatic(HttpClientUtil.class)) {
            http.when(() -> HttpClientUtil.doGet(eq(UserServiceImpl.WECHAT_LOGIN), anyMap()))
                    .thenThrow(new IOException("connection timed out"));

            assertThatThrownBy(() -> userService.wxLogin(loginRequest()))
                    .isInstanceOf(LoginFailedException.class).hasMessage(MessageConstant.LOGIN_FAILED);
            verifyNoInteractions(userMapper);
        }
    }

    private void stubOrderAddress() {
        BaseContext.setCurrentId(USER_ID);
        AddressBook address = new AddressBook();
        address.setId(ADDRESS_ID);
        when(addressBookMapper.getById(ADDRESS_ID, USER_ID)).thenReturn(address);
    }

    private OrdersSubmitDTO orderRequest() {
        OrdersSubmitDTO request = new OrdersSubmitDTO();
        request.setAddressBookId(ADDRESS_ID);
        request.setPackAmount(1);
        request.setTablewareNumber(0);
        return request;
    }

    private UserLoginDTO loginRequest() {
        UserLoginDTO request = new UserLoginDTO();
        request.setCode("test-code");
        return request;
    }
}

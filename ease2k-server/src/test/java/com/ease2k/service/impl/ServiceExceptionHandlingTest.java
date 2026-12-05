package com.ease2k.service.impl;

import com.ease2k.constant.MessageConstant;
import com.ease2k.context.BaseContext;
import com.ease2k.dto.OrdersSubmitDTO;
import com.ease2k.dto.ShoppingCartDTO;
import com.ease2k.dto.UserLoginDTO;
import com.ease2k.entity.AddressBook;
import com.ease2k.entity.ShoppingCart;
import com.ease2k.exception.LoginFailedException;
import com.ease2k.exception.OrderBusinessException;
import com.ease2k.exception.ShoppingCartBusinessException;
import com.ease2k.exception.UserNotLoginException;
import com.ease2k.mapper.AddressBookMapper;
import com.ease2k.mapper.DishMapper;
import com.ease2k.mapper.OrderDetailMapper;
import com.ease2k.mapper.OrderMapper;
import com.ease2k.mapper.SetmealMapper;
import com.ease2k.mapper.ShoppingCartMapper;
import com.ease2k.mapper.UserMapper;
import com.ease2k.properties.WeChatProperties;
import com.ease2k.utils.HttpClientUtil;
import org.junit.jupiter.api.AfterEach;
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
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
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
    private DishMapper dishMapper;
    @Mock
    private SetmealMapper setmealMapper;
    @Mock
    private UserMapper userMapper;
    @Mock
    private WeChatProperties weChatProperties;
    @InjectMocks
    private OrderServiceImpl orderService;
    @InjectMocks
    private ShoppingCartServiceImpl shoppingCartService;
    @InjectMocks
    private UserServiceImpl userService;

    @AfterEach
    void clearCurrentUser() {
        BaseContext.removeCurrentId();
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

    @Test
    void keepsTheCartWhenOrderDetailsCannotBeSaved() {
        stubOrderAddress();
        when(shoppingCartMapper.listByUserIdForUpdate(USER_ID)).thenReturn(List.of(
                ShoppingCart.builder().id(1L).dishId(PRODUCT_ID).build()));
        doThrow(new DataIntegrityViolationException("无法写入订单明细"))
                .when(orderDetailMapper).insertBatch(any());

        assertThatThrownBy(() -> orderService.submitOrder(orderRequest()))
                .isInstanceOf(DataIntegrityViolationException.class);
        verify(orderMapper).insert(any());
        verify(shoppingCartMapper, never()).deleteByUserIdAndIds(any(), any());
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

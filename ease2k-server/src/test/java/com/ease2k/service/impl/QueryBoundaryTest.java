package com.ease2k.service.impl;

import com.ease2k.context.BaseContext;
import com.ease2k.dto.*;
import com.ease2k.exception.BaseException;
import com.ease2k.exception.ShoppingCartBusinessException;
import com.ease2k.mapper.*;
import com.ease2k.service.OrderPricingService;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class QueryBoundaryTest {
    @Mock private ShoppingCartMapper carts;
    @Mock private OrderPricingService pricing;
    @InjectMocks private ShoppingCartServiceImpl cart;
    @Mock private OrderMapper orders;
    @Mock private UserMapper users;
    @InjectMocks private WorkspaceServiceImpl workspace;
    @Mock private DishMapper dishMapper;
    @InjectMocks private DishServiceImpl dishService;
    @Mock private SetmealMapper setmealMapper;
    @InjectMocks private SetmealServiceImpl setmealService;
    @Mock private EmployeeMapper employeeMapper;
    @InjectMocks private EmployeeServiceImpl employeeService;
    @Mock private CategoryMapper categoryMapper;
    @InjectMocks private CategoryServiceImpl categoryService;

    /** 模拟 Mapper 不会触发分页插件的自动清理。 */
    @AfterEach
    void clearContext() {
        BaseContext.removeCurrentId();
        PageHelper.clearPage();
    }

    /** 四个分页入口都应先校验再查询。 */
    @ParameterizedTest
    @CsvSource({"0,10", "1,0", "1,101", "1,100", "1,1"})
    void checksPageLimits(int page, int size) {
        var dish = new DishPageQueryDTO();
        dish.setPage(page);
        dish.setPageSize(size);
        var setmeal = new SetmealPageQueryDTO();
        setmeal.setPage(page);
        setmeal.setPageSize(size);
        var employee = new EmployeePageQueryDTO();
        employee.setPage(page);
        employee.setPageSize(size);
        var category = new CategoryPageQueryDTO();
        category.setPage(page);
        category.setPageSize(size);
        if (page < 1 || size < 1 || size > 100) {
            assertThrows(BaseException.class, () -> dishService.pageQuery(dish));
            assertThrows(BaseException.class, () -> setmealService.pageQuery(setmeal));
            assertThrows(BaseException.class, () -> employeeService.pageQuery(employee));
            assertThrows(BaseException.class, () -> categoryService.pageQuery(category));
            verifyNoInteractions(dishMapper, setmealMapper, employeeMapper, categoryMapper);
            return;
        }
        when(dishMapper.pageQuery(dish)).thenReturn(new Page<>());
        assertNotNull(dishService.pageQuery(dish));
        when(setmealMapper.pageQuery(setmeal)).thenReturn(new Page<>());
        assertNotNull(setmealService.pageQuery(setmeal));
        when(employeeMapper.pageQuery(employee)).thenReturn(new Page<>());
        assertNotNull(employeeService.pageQuery(employee));
        when(categoryMapper.pageQuery(category)).thenReturn(new Page<>());
        assertNotNull(categoryService.pageQuery(category));
    }

    /** 不合法的原始请求在购物车加锁前拒绝。 */
    @Test
    void rejectsInvalidImportsBeforeLocking() {
        BaseContext.setCurrentId(1L);
        assertThrows(ShoppingCartBusinessException.class, () -> cart.importItems(null));
        assertThrows(ShoppingCartBusinessException.class, () -> cart.importItems(
                Collections.nCopies(101, new CartImportDTO(1L, null, null, 1))));
        for (var item : List.of(new CartImportDTO(1L, null, null, -1), new CartImportDTO(1L, null, null, 0),
                new CartImportDTO(1L, null, null, 10000), new CartImportDTO(0L, null, null, 1),
                new CartImportDTO(null, null, null, 1), new CartImportDTO(1L, 2L, null, 1),
                new CartImportDTO(1L, null, "辣".repeat(1025), 1))) {
            assertThrows(ShoppingCartBusinessException.class, () -> cart.importItems(List.of(item)));
        }
        verifyNoInteractions(carts, pricing);
    }

    /** 目标数量按相同规格合并，超过上限不写入。 */
    @Test
    void limitsCombinedQuantity() {
        BaseContext.setCurrentId(1L);
        var item = new CartImportDTO(1L, null, null, 5000);
        assertThrows(ShoppingCartBusinessException.class, () -> cart.importItems(List.of(item, item)));
        verify(carts, never()).insertBatch(any());
        verify(carts, never()).updateBatch(anyLong(), any());
    }

    /** 空列表只读，合法上界可以提交。 */
    @Test
    void acceptsImportBoundaries() {
        BaseContext.setCurrentId(1L);
        assertTrue(cart.importItems(List.of()).isEmpty());
        verify(carts).listByUserId(1L);
        verify(carts, never()).listByUserIdForUpdate(anyLong());
        var items = new java.util.ArrayList<CartImportDTO>();
        items.add(new CartImportDTO(1L, null, "茶".repeat(1024), 9999));
        items.addAll(Collections.nCopies(99, new CartImportDTO(2L, null, null, 1)));
        cart.importItems(items);
        verify(carts).insertBatch(argThat(rows -> rows.size() == 2 && rows.getFirst().getNumber() == 9999));
    }

    /** 首页只查一次订单，平均客单价四舍五入到分。 */
    @Test
    void aggregatesOnce() {
        when(orders.businessSummary(any(), any())).thenReturn(
                new OrderMapper.BusinessOrderSummary(4, 2, new BigDecimal("10.01")));
        var data = workspace.getBusinessData();
        assertEquals(5.01, data.getUnitPrice());
        assertEquals(0.5, data.getOrderCompletionRate());
        assertEquals(10.01, data.getTurnover());
        verify(orders).businessSummary(any(), any());
        verifyNoMoreInteractions(orders);
    }
}

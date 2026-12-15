package com.ease2k;

import com.ease2k.context.BaseContext;
import com.ease2k.dto.CartImportDTO;
import com.ease2k.dto.ShoppingCartDTO;
import com.ease2k.entity.OrderDetail;
import com.ease2k.entity.Orders;
import com.ease2k.entity.ShoppingCart;
import com.ease2k.exception.OrderBusinessException;
import com.ease2k.mapper.*;
import com.ease2k.controller.admin.WorkspaceController;
import com.ease2k.service.MenuService;
import com.ease2k.service.MenuSalesService;
import com.ease2k.service.OrderPricingService;
import com.ease2k.service.impl.CategoryServiceImpl;
import com.ease2k.service.impl.DishServiceImpl;
import com.ease2k.service.impl.SetmealServiceImpl;
import com.ease2k.service.impl.WorkspaceServiceImpl;
import com.ease2k.service.impl.ShoppingCartServiceImpl;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactory;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.BeanUtils;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import static org.junit.jupiter.api.Assertions.*;

/** 显式指定 -Dtest=DatabaseIT 时才运行，仅连接本机专用测试库。 */
class DatabaseIT {

    /** 使用专用测试库和正式 Mapper 配置。 */
    private SqlSessionFactory sessionFactory() throws Exception {
        int port = Integer.parseInt(System.getenv("EASE2K_TEST_PORT"));
        String url = "jdbc:mysql://127.0.0.1:" + port + "/p3_test";
        var source = new UnpooledDataSource("com.mysql.cj.jdbc.Driver", url,
                System.getenv("EASE2K_TEST_USER"), System.getenv("EASE2K_TEST_PASSWORD"));
        var config = new Configuration(new Environment("test", new JdbcTransactionFactory(), source));
        config.setMapUnderscoreToCamelCase(true);
        config.getTypeAliasRegistry().registerAliases("com.ease2k.entity");
        for (String name : List.of("Category", "Dish", "DishFlavor", "Setmeal", "SetmealDish",
                "SetmealDrink", "ShoppingCart", "Checkout", "Order", "OrderDetail", "User")) {
            String path = "mapper/" + name + "Mapper.xml";
            try (var input = getClass().getClassLoader().getResourceAsStream(path)) {
                new XMLMapperBuilder(input, config, path, config.getSqlFragments()).parse();
            }
        }

        return new SqlSessionFactoryBuilder().build(config);
    }

    /** 复用正式 Mapper 和定价逻辑，全程在同一未提交事务中验证。 */
    @Test
    void menuCartOrderAndStatistics() throws Exception {
        try (var session = sessionFactory().openSession(false)) {
            BaseContext.setCurrentId(100L);
            var dishes = session.getMapper(DishMapper.class);
            var meals = session.getMapper(SetmealMapper.class);
            var drinks = session.getMapper(SetmealDrinkMapper.class);
            // 直连 Mapper 验证两条聚合调用链，不依赖 Redis。
            var categories = session.getMapper(CategoryMapper.class);
            var components = session.getMapper(SetmealDishMapper.class);
            assertEquals(List.of(1L), components.getSetmealIdsByDishIds(List.of(1L)));
            var menu = new MenuService(
                    new CategoryServiceImpl(categories, dishes, meals, null),
                    new DishServiceImpl(categories, dishes, session.getMapper(DishFlavorMapper.class),
                            components, drinks, meals, null, null),
                    new SetmealServiceImpl(categories, meals, components, drinks, null),
                    new MenuSalesService(session.getMapper(OrderDetailMapper.class))).menu();
            assertEquals(2, menu.categories().size());
            assertEquals(2, menu.dishes().size());
            assertEquals(1, menu.dishes().getFirst().getFlavors().size());
            assertEquals(1, menu.setmeals().getFirst().getDrinkOptions().size());
            var overview = new WorkspaceController(new WorkspaceServiceImpl(session.getMapper(OrderMapper.class),
                    session.getMapper(UserMapper.class), dishes, meals)).overview().getData();
            assertEquals(2, overview.dishes().getSold());
            assertEquals(1, overview.setmeals().getSold());

            var pricing = new OrderPricingService(session.getMapper(CheckoutMapper.class));
            var cart = new ShoppingCartServiceImpl(session.getMapper(ShoppingCartMapper.class), pricing,
                    dishes, drinks);
            var single = new ShoppingCartDTO();
            single.setDishId(1L);
            single.setDishFlavor("标准");
            assertEquals(1, cart.add(single).getFirst().getNumber());
            var batch = List.of(new CartImportDTO(1L, null, "标准", 3),
                    new CartImportDTO(null, 1L, "柠檬茶", 1));
            assertEquals(3, cart.importItems(batch).getFirst().getNumber());
            var rows = cart.importItems(batch);
            assertEquals(2, rows.size());
            assertEquals(3, rows.getFirst().getNumber());
            assertEquals(new BigDecimal("16.00"), rows.getLast().getAmount());
            // 失效规格不应让同批中的有效商品提前写入。
            assertThrows(OrderBusinessException.class, () -> cart.importItems(List.of(
                    new CartImportDTO(2L, null, null, 1), new CartImportDTO(1L, null, "失效", 1))));
            assertEquals(2, cart.showShoppingCart().size());

            var begin = LocalDate.of(2026, 1, 1).atStartOfDay();
            var order = Orders.builder().number("integration").userId(100L).addressBookId(1L)
                    .orderTime(begin).status(Orders.COMPLETED).payStatus(Orders.PAID).build();
            pricing.calculateOrderAmount(rows, order);
            assertEquals(new BigDecimal("62.00"), order.getAmount());
            var orders = session.getMapper(OrderMapper.class);
            // 空区间、仅未完成和仅完成订单分别校验计数及营业额。
            var empty = orders.businessSummary(begin, begin.plusDays(1));
            assertEquals(0, empty.total());
            assertEquals(0, empty.completed());
            assertEquals(0, empty.turnover().signum());
            orders.insert(order);
            var completed = orders.businessSummary(begin, begin.plusDays(1));
            assertEquals(1, completed.total());
            assertEquals(1, completed.completed());
            assertEquals(order.getAmount(), completed.turnover());
            orders.insert(Orders.builder().number("pending-test").userId(100L).addressBookId(1L)
                    .orderTime(begin.plusDays(1)).status(Orders.PENDING_PAYMENT).payStatus(Orders.UN_PAID)
                    .amount(BigDecimal.TEN).build());
            var pending = orders.businessSummary(begin.plusDays(1), begin.plusDays(2));
            assertEquals(1, pending.total());
            assertEquals(0, pending.completed());
            assertEquals(0, pending.turnover().signum());
            var mixed = orders.businessSummary(begin, begin.plusDays(2));
            assertEquals(2, mixed.total());
            assertEquals(1, mixed.completed());
            assertEquals(order.getAmount(), mixed.turnover());
            var details = session.getMapper(OrderDetailMapper.class);
            details.insertBatch(rows.stream().map(row -> {
                var detail = new OrderDetail();
                BeanUtils.copyProperties(row, detail, "id");
                detail.setOrderId(order.getId());
                return detail;
            }).toList());
            assertEquals(2, details.listByOrderIds(List.of(order.getId())).size());
            var stats = orders.dailyOrders(begin, begin.plusDays(1)).getFirst();
            assertEquals(1, stats.completed());
            assertEquals(order.getAmount(), stats.turnover());
            assertEquals(2, cart.sub(single).getFirst().getNumber());
            assertTrue(cart.cleanShoppingCart().isEmpty());
            assertTrue(cart.showShoppingCart().isEmpty());
            session.rollback();
        } finally {
            BaseContext.removeCurrentId();
        }
    }

    /** 减购可读取其他事务锁住的条目，并持有目标行锁直到事务结束。 */
    @Test
    void subtractLocksTargetButReadsOtherCartRowsWithoutWaiting() throws Exception {
        var factory = sessionFactory();
        long userId = ThreadLocalRandom.current().nextLong(1_000_000L, Long.MAX_VALUE);
        try (var setup = factory.openSession(false)) {
            var mapper = setup.getMapper(ShoppingCartMapper.class);
            mapper.insertBatch(List.of(
                    ShoppingCart.builder().userId(userId).dishId(1L).name("减购目标")
                            .number(3).amount(BigDecimal.TEN).build(),
                    ShoppingCart.builder().userId(userId).dishId(2L).name("同时修改的条目")
                            .number(4).amount(BigDecimal.TEN).build()));
            var original = mapper.listByUserId(userId);
            setup.commit();

            try (var other = factory.openSession(false); var subtract = factory.openSession(false)) {
                // 另一个事务更新第二行但暂不提交，返回整篮时应读取它上次提交的数量。
                var otherRow = original.getLast();
                otherRow.setNumber(5);
                other.getMapper(ShoppingCartMapper.class).updateNumberById(otherRow);
                try (var statement = subtract.getConnection().createStatement()) {
                    statement.execute("SET SESSION innodb_lock_wait_timeout = 2");
                }

                BaseContext.setCurrentId(userId);
                var cart = new ShoppingCartServiceImpl(subtract.getMapper(ShoppingCartMapper.class),
                        new OrderPricingService(subtract.getMapper(CheckoutMapper.class)),
                        subtract.getMapper(DishMapper.class), subtract.getMapper(SetmealDrinkMapper.class));
                var request = new ShoppingCartDTO();
                request.setDishId(1L);
                assertEquals(List.of(2, 4), cart.sub(request).stream().map(ShoppingCart::getNumber).toList());

                // 用另一连接尝试立即加锁，确认减购目标行在提交前仍受保护。
                try (var statement = other.getConnection().prepareStatement(
                        "SELECT id FROM shopping_cart WHERE id = ? FOR UPDATE NOWAIT")) {
                    statement.setLong(1, original.getFirst().getId());
                    assertEquals(3572, assertThrows(SQLException.class, statement::executeQuery).getErrorCode());
                }
                subtract.commit();
                other.rollback();
                assertEquals(List.of(2, 4), mapper.listByUserId(userId).stream().map(ShoppingCart::getNumber).toList());
            } finally {
                BaseContext.removeCurrentId();
                mapper.DeleteByUserId(userId);
                setup.commit();
            }
        }
    }
}

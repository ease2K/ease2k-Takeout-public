package com.ease2k.service.impl;

import com.ease2k.constant.MessageConstant;
import com.ease2k.constant.StatusConstant;
import com.ease2k.context.BaseContext;
import com.ease2k.dto.OrdersPageQueryDTO;
import com.ease2k.dto.OrdersSubmitDTO;
import com.ease2k.entity.AddressBook;
import com.ease2k.entity.Dish;
import com.ease2k.entity.Notification;
import com.ease2k.entity.OrderDetail;
import com.ease2k.entity.Orders;
import com.ease2k.entity.ShoppingCart;
import com.ease2k.exception.OrderBusinessException;
import com.ease2k.exception.UserNotLoginException;
import com.ease2k.mapper.AddressBookMapper;
import com.ease2k.mapper.DishMapper;
import com.ease2k.mapper.OrderDetailMapper;
import com.ease2k.mapper.OrderMapper;
import com.ease2k.mapper.SetmealDrinkMapper;
import com.ease2k.mapper.SetmealDrinkMapper.DrinkOption;
import com.ease2k.mapper.SetmealDrinkMapper.DrinkSelection;
import com.ease2k.mapper.SetmealMapper;
import com.ease2k.mapper.ShoppingCartMapper;
import com.ease2k.result.PageResult;
import com.ease2k.service.NotificationService;
import com.ease2k.service.OrderService;
import com.ease2k.vo.OrderStatisticsVO;
import com.ease2k.vo.OrderSubmitVO;
import com.ease2k.vo.OrderVO;
import com.ease2k.vo.SetmealVO;
import com.ease2k.websocket.OrderNotice;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import io.swagger.v3.oas.annotations.Operation;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
@Slf4j
public class OrderServiceImpl implements OrderService {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");
    private static final long PAYMENT_WINDOW_MINUTES = 15;
    private static final String ORDER_REMINDER_KEY_PREFIX = "order:reminder:";
    private static final Duration ORDER_REMINDER_INTERVAL = Duration.ofSeconds(60);
    private static final DefaultRedisScript<Long> RELEASE_REMINDER_LIMIT = new DefaultRedisScript<>("""
            if redis.call('get', KEYS[1]) == ARGV[1] then
                return redis.call('del', KEYS[1])
            end
            return 0
            """, Long.class);
    private static final long IMMEDIATE_ORDER_TIMEOUT_MINUTES = 90;
    private static final long RESERVED_ORDER_TIMEOUT_MINUTES = 60;
    private static final int MAX_ADMIN_ORDER_REASON_LENGTH = 255;
    private static final Set<Integer> ADMIN_SEARCH_ORDER_STATUSES = Set.of(
            Orders.PENDING_PAYMENT,      // 1 待付款
            Orders.TO_BE_CONFIRMED,      // 2 待接单
            Orders.CONFIRMED,            // 3 待派送
            Orders.DELIVERY_IN_PROGRESS, // 4 派送中
            Orders.COMPLETED,            // 5 已完成
            Orders.CANCELLED             // 6 已取消
    );

    @Autowired
    private OrderMapper orderMapper;

    @Autowired
    private OrderDetailMapper orderDetailMapper;

    @Autowired
    private AddressBookMapper addressBookMapper;

    @Autowired
    private ShoppingCartMapper shoppingCartMapper;

    @Autowired
    private DishMapper dishMapper;

    @Autowired
    private SetmealMapper setmealMapper;

    @Autowired
    private SetmealDrinkMapper setmealDrinkMapper;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Autowired
    private ApplicationEventPublisher eventPublisher;

    @Autowired
    private NotificationService notificationService;

    /**
     * 订单提交
     * @param ordersSubmitDTO
     * @return
     */
    @Override
    @Transactional
    public OrderSubmitVO submitOrder(OrdersSubmitDTO ordersSubmitDTO) {
        Long userId = BaseContext.getCurrentId();
        // 用户未登录
        if (userId == null) {
            throw new UserNotLoginException(MessageConstant.USER_NOT_LOGIN);
        }

        // 地址簿不存在
        AddressBook addressBook = addressBookMapper.getById(ordersSubmitDTO.getAddressBookId(), userId);

        if (addressBook == null) {
            throw new OrderBusinessException(MessageConstant.ADDRESS_BOOK_IS_NULL);
        }

        // 地址簿id为空
        Long addressBookId = addressBook.getId();
        if (addressBookId == null || addressBookId <= 0) {
            throw new OrderBusinessException(MessageConstant.ADDRESS_BOOK_IS_NULL);
        }

        // 锁定本次下单的购物车条目，防止重复提交使用同一批商品
        List<ShoppingCart> shoppingCartList = shoppingCartMapper.listByUserIdForUpdate(userId);
        if (CollectionUtils.isEmpty(shoppingCartList)) {
            throw new OrderBusinessException(MessageConstant.SHOPPING_CART_IS_NULL);
        }

        //向订单插入1条数据
        Orders orders = new Orders();
        BeanUtils.copyProperties(ordersSubmitDTO, orders);
        applySetmealDrinkPricing(shoppingCartList, orders);
        orders.setOrderTime(LocalDateTime.now(BUSINESS_ZONE));
        orders.setPayMethod(Orders.SIMULATED_PAYMENT);
        orders.setPayStatus(Orders.UN_PAID);
        orders.setStatus(Orders.PENDING_PAYMENT);
        orders.setNumber(UUID.randomUUID().toString().replace("-", ""));
        orders.setPhone(addressBook.getPhone());
        orders.setConsignee(addressBook.getConsignee());
        orders.setAddress(Stream.of(addressBook.getProvinceName(), addressBook.getCityName(),
                        addressBook.getDistrictName(), addressBook.getDetail())
                .filter(StringUtils::hasText)
                .collect(Collectors.joining("")));
        orders.setUserId(userId);

        orderMapper.insert(orders);

        List<OrderDetail> orderDetailList = new ArrayList<>(shoppingCartList.size());


        //向订单明细插入多条数据
        for (ShoppingCart cart : shoppingCartList) {
            OrderDetail orderDetail = new OrderDetail();
            BeanUtils.copyProperties(cart, orderDetail, "id");
            orderDetail.setOrderId(orders.getId());
            orderDetailList.add(orderDetail);
        }
        orderDetailMapper.insertBatch(orderDetailList);

        // 订单明细写入后，清理本次下单的购物车条目
        List<Long> cartIds = shoppingCartList.stream().map(ShoppingCart::getId).toList();
        shoppingCartMapper.deleteByUserIdAndIds(userId, cartIds);

        //返回订单提交结果
        return OrderSubmitVO.builder()
                .id(orders.getId())
                .orderNumber(orders.getNumber())
                .orderAmount(orders.getAmount())
                .orderTime(orders.getOrderTime())
                .build();
    }

    /**
     * 套餐饮品价格应用
     * @param cart
     * @param order
     */
    @Operation(summary = "套餐饮品价格应用")
    private void applySetmealDrinkPricing(List<ShoppingCart> cart, Orders order) {
        List<Long> setmealIds = cart.stream().map(ShoppingCart::getSetmealId)
                .filter(Objects::nonNull).distinct().toList();
        if (setmealIds.isEmpty()) {
            return;
        }
        var options = setmealDrinkMapper.list(setmealIds).stream().collect(Collectors.groupingBy(DrinkOption::setmealId));
        if (options.isEmpty()) {
            return;
        }
        for (ShoppingCart item : cart) {
            List<DrinkOption> drinks = options.get(item.getSetmealId());
            if (drinks != null && DrinkOption.availableSelection(drinks, item.getDishFlavor()).isEmpty()) {
                throw new OrderBusinessException("套餐饮品已不可用，请重新选择");
            }
        }

        // 结算页的配送费为 6 元，打包费为每份商品 1 元。
        int packAmount = cart.stream().mapToInt(ShoppingCart::getNumber).sum();
        BigDecimal total = cart.stream()
                .map(item -> item.getAmount().multiply(BigDecimal.valueOf(item.getNumber())))
                .reduce(BigDecimal.valueOf(6L + packAmount), BigDecimal::add);
        order.setPackAmount(packAmount);
        order.setAmount(total);
    }

    /**
     * 模拟支付
     * @param orderNumber
     */
    @Override
    @Transactional
    @Operation(summary = "模拟支付")
    public void simulatePayment(String orderNumber) {
        Long userId = BaseContext.getCurrentId();
        if (userId == null) {
            throw new UserNotLoginException(MessageConstant.USER_NOT_LOGIN);
        }
        if (!StringUtils.hasText(orderNumber)) {
            throw new OrderBusinessException(MessageConstant.ORDER_NOT_FOUND);
        }

        Orders order = orderMapper.findForPayment(orderNumber, userId);
        if (order == null) {
            throw new OrderBusinessException(MessageConstant.ORDER_NOT_FOUND);
        }
        if (Orders.PAID.equals(order.getPayStatus())
                && Orders.SIMULATED_PAYMENT.equals(order.getPayMethod())
                && !Orders.CANCELLED.equals(order.getStatus())) {
            return;
        }
        if (!Orders.PENDING_PAYMENT.equals(order.getStatus()) || !Orders.UN_PAID.equals(order.getPayStatus())
                || order.getOrderTime() == null) {
            throw new OrderBusinessException(MessageConstant.ORDER_STATUS_ERROR);
        }

        LocalDateTime checkoutTime = LocalDateTime.now(BUSINESS_ZONE);
        if (!checkoutTime.isBefore(order.getOrderTime().plusMinutes(PAYMENT_WINDOW_MINUTES))) {
            throw new OrderBusinessException(MessageConstant.ORDER_PAYMENT_EXPIRED);
        }

        order.setStatus(Orders.TO_BE_CONFIRMED);
        order.setPayStatus(Orders.PAID);
        order.setPayMethod(Orders.SIMULATED_PAYMENT);
        order.setCheckoutTime(checkoutTime);
        orderMapper.updatePayment(order);
        OrderNotice notice = OrderNotice.newOrder(order, orderNumber);
        notificationService.record(Notification.NEW_ORDER, order.getId(), notice.content(), checkoutTime);
        eventPublisher.publishEvent(notice);
    }

    /**
     * 分页查询当前用户的历史订单
     * @param page
     * @param pageSize
     * @param status
     * @return
     */
    @Override
    @Transactional(readOnly = true)
    @Operation(summary = "分页查询当前用户的历史订单")
    public PageResult historyOrders(int page, int pageSize, Integer status) {
        Long userId = requireUserId();
        validateOrderPage(page, pageSize);

        PageHelper.startPage(page, pageSize);
        Page<Orders> orders = orderMapper.pageByUser(userId, status);
        return new PageResult(orders.getTotal(), loadOrderPageRecords(orders));
    }

    /**
     * 管理端按条件分页查询订单
     * @param query
     * @return
     */
    @Override
    @Transactional(readOnly = true)
    public PageResult adminOrderSearch(OrdersPageQueryDTO query) {
        validateOrderPage(query.getPage(), query.getPageSize());
        Integer status = query.getStatus();
        if (status != null && !ADMIN_SEARCH_ORDER_STATUSES.contains(status)) {
            throw new OrderBusinessException(MessageConstant.ORDER_STATUS_ERROR);
        }
        if (query.getBeginTime() != null && query.getEndTime() != null
                && query.getBeginTime().isAfter(query.getEndTime())) {
            throw new OrderBusinessException("结束时间不能早于开始时间");
        }

        PageHelper.startPage(query.getPage(), query.getPageSize());
        Page<Orders> orders = orderMapper.pageForAdmin(query);
        List<OrderVO> records = loadOrderPageRecords(orders);
        for (OrderVO record : records) {
            String orderDishes = record.getOrderDetailList().stream()
                    .map(detail -> detail.getName() + " × " + detail.getNumber())
                    .collect(Collectors.joining("，"));
            record.setOrderDishes(orderDishes);
        }
        return new PageResult(orders.getTotal(), records);
    }

    @Override
    public OrderStatisticsVO adminOrderStatistics() {
        return orderMapper.countAdminOrderStatuses();
    }

    /**
     * 自动完成超过配送时限的订单
     */
    @Override
    @Operation(summary = "自动完成超过配送时限的订单")
    public int completeOverdueDeliveryOrders() {
        LocalDateTime now = LocalDateTime.now(BUSINESS_ZONE);
        LocalDateTime immediateCutoff = now.minusMinutes(IMMEDIATE_ORDER_TIMEOUT_MINUTES);
        LocalDateTime reservationCutoff = now.minusMinutes(RESERVED_ORDER_TIMEOUT_MINUTES);
        return orderMapper.completeOverdueDeliveryOrders(now, immediateCutoff, reservationCutoff);
    }

    /**
     * 查询订单详情
     * @param id
     * @return
     */
    @Override
    @Transactional(readOnly = true)
    @Operation(summary = "查询订单详情")
    public OrderVO orderDetail(Long id) {
        Orders order = requireOrder(id, requireUserId(), false);
        return toOrderVO(order, orderDetailMapper.listByOrderIds(List.of(order.getId())));
    }

    @Override
    @Transactional(readOnly = true)
    public OrderVO adminOrderDetail(Long id) {
        Orders order = orderMapper.findById(id);
        if (order == null) {
            throw new OrderBusinessException(MessageConstant.ORDER_NOT_FOUND);
        }
        return toOrderVO(order, orderDetailMapper.listByOrderIds(List.of(order.getId())));
    }

    /**
     * 管理端接单，将已支付且待接单的订单转为待派送。
     * @param id
     */
    @Override
    @Transactional
    public void adminConfirmOrder(Long id) {
        validateAdminOrderId(id);
        if (orderMapper.confirmPaidOrder(id) > 0) {
            return;
        }

        Orders order = orderMapper.findById(id);
        if (order == null) {
            throw new OrderBusinessException(MessageConstant.ORDER_NOT_FOUND);
        }
        // 同一笔订单已被接单时，重复请求可以直接返回成功。
        if (Orders.CONFIRMED.equals(order.getStatus()) && Orders.PAID.equals(order.getPayStatus())) {
            return;
        }
        throw new OrderBusinessException("只有已支付且待接单的订单可以接单");
    }

    /**
     * 管理端派送订单，将已接单的订单转为派送中。
     * @param id
     */
    @Override
    @Transactional
    public void adminDeliverOrder(Long id) {
        advancePaidDeliveryOrder(id, Orders.CONFIRMED, Orders.DELIVERY_IN_PROGRESS,
                "只有已支付且待派送的订单可以派送");
    }

    /**
     * 管理端完成订单，将派送中的订单转为已完成。
     * @param id
     */
    @Override
    @Transactional
    public void adminCompleteOrder(Long id) {
        advancePaidDeliveryOrder(id, Orders.DELIVERY_IN_PROGRESS, Orders.COMPLETED,
                "只有已支付且派送中的订单可以完成");
    }

    /**
     * 管理端拒单，将已接单的订单转为已拒单。
     * @param id
     * @param rejectionReason
     */
    @Override
    @Transactional
    public void adminRejectOrder(Long id, String rejectionReason) {
        String reason = validateAdminOrderReason(rejectionReason, "拒单");
        Orders order = requireAdminOrderForUpdate(id);
        if (Orders.CANCELLED.equals(order.getStatus()) && StringUtils.hasText(order.getRejectionReason())) {
            return;
        }
        if (!Orders.TO_BE_CONFIRMED.equals(order.getStatus()) || !Orders.PAID.equals(order.getPayStatus())) {
            throw new OrderBusinessException("只有已支付且待接单的订单可以拒单");
        }
        order.setRejectionReason(reason);
        finishAdminCancellation(order);
    }

    /**
     * 管理端取消订单，将已接单的订单转为已取消。
     * @param id
     * @param cancelReason
     */
    @Override
    @Transactional
    public void adminCancelOrder(Long id, String cancelReason) {
        String reason = validateAdminOrderReason(cancelReason, "取消");
        Orders order = requireAdminOrderForUpdate(id);
        Integer status = order.getStatus();
        if (Orders.CANCELLED.equals(status)) {
            return;
        }

        boolean pendingPayment = Orders.PENDING_PAYMENT.equals(status) && Orders.UN_PAID.equals(order.getPayStatus());
        boolean paidDelivery = (Orders.CONFIRMED.equals(status) || Orders.DELIVERY_IN_PROGRESS.equals(status))
                && Orders.PAID.equals(order.getPayStatus());
        if (!pendingPayment && !paidDelivery) {
            throw new OrderBusinessException("只有待付款、待派送或派送中的订单可以取消");
        }
        order.setCancelReason(reason);
        finishAdminCancellation(order);
    }

    /**
     * 管理端接单、派送、完成订单的通用方法。
     * @param id 订单 ID
     * @param expectedStatus 期望的当前状态
     * @param nextStatus 要更新为的状态
     * @param errorMessage 错误提示信息
     */
    private void advancePaidDeliveryOrder(Long id, Integer expectedStatus, Integer nextStatus, String errorMessage) {
        Orders order = requireAdminOrderForUpdate(id);
        if (!Orders.PAID.equals(order.getPayStatus())) {
            throw new OrderBusinessException(errorMessage);
        }
        if (nextStatus.equals(order.getStatus())) {
            return;
        }
        if (!expectedStatus.equals(order.getStatus())) {
            throw new OrderBusinessException(errorMessage);
        }

        order.setStatus(nextStatus);
        if (Orders.COMPLETED.equals(nextStatus) && order.getDeliveryTime() == null) {
            order.setDeliveryTime(LocalDateTime.now(BUSINESS_ZONE));
        }
        orderMapper.updateAdminDeliveryState(order);
    }

    /**
     * 完成管理端订单取消操作。
     * @param order 订单对象
     */
    private void finishAdminCancellation(Orders order) {
        if (Orders.PAID.equals(order.getPayStatus())) {
            if (!Orders.SIMULATED_PAYMENT.equals(order.getPayMethod())) {
                throw new OrderBusinessException("当前支付方式暂不支持退款，订单未取消");
            }
            order.setPayStatus(Orders.REFUND);
        }

        order.setStatus(Orders.CANCELLED);
        order.setCancelTime(LocalDateTime.now(BUSINESS_ZONE));
        orderMapper.updateAdminCancellation(order);
    }

    /**
     * 获取管理端订单对象，并加锁。
     * @param id 订单 ID
     * @return 订单对象
     */
    private Orders requireAdminOrderForUpdate(Long id) {
        validateAdminOrderId(id);
        Orders order = orderMapper.findByIdForUpdate(id);
        if (order == null) {
            throw new OrderBusinessException(MessageConstant.ORDER_NOT_FOUND);
        }
        return order;
    }

    /**
     * 验证管理端订单 ID。
     * @param id 订单 ID
     */
    private void validateAdminOrderId(Long id) {
        if (id == null || id <= 0) {
            throw new OrderBusinessException("订单 ID 必须为正整数");
        }
    }

    /**
     * 验证管理端订单操作原因。
     * @param reason 原因
     * @param action 操作类型（如“拒单”、“取消”）
     * @return 去除首尾空格后的原因
     */
    private String validateAdminOrderReason(String reason, String action) {
        if (!StringUtils.hasText(reason)) {
            throw new OrderBusinessException("请输入" + action + "原因");
        }
        String trimmedReason = reason.strip();
        if (trimmedReason.length() > MAX_ADMIN_ORDER_REASON_LENGTH) {
            throw new OrderBusinessException(action + "原因最多 " + MAX_ADMIN_ORDER_REASON_LENGTH + " 个字符");
        }
        return trimmedReason;
    }

    /**
     * 客户催单
     * @param id
     */
    @Override
    @Transactional
    public void remindOrder(Long id) {
        Orders order = requireOrder(id, requireUserId(), true);
        if (!Orders.TO_BE_CONFIRMED.equals(order.getStatus()) || !Orders.PAID.equals(order.getPayStatus())) {
            throw new OrderBusinessException("只有已支付且待接单的订单可以催单");
        }

        String reminderKey = ORDER_REMINDER_KEY_PREFIX + id;
        String reminderToken = UUID.randomUUID().toString();
        Boolean accepted;
        try {
            accepted = stringRedisTemplate.opsForValue()
                    .setIfAbsent(reminderKey, reminderToken, ORDER_REMINDER_INTERVAL);
        } catch (DataAccessException ex) {
            log.warn("保存催单限频记录失败，订单 ID：{}", id, ex);
            throw new OrderBusinessException("催单暂时不可用，请稍后再试");
        }
        if (!Boolean.TRUE.equals(accepted)) {
            throw new OrderBusinessException("催单过于频繁，请稍后再试");
        }

        releaseReminderLimitOnRollback(reminderKey, reminderToken);
        OrderNotice notice = OrderNotice.reminder(order);
        notificationService.record(Notification.ORDER_REMINDER, order.getId(), notice.content(), LocalDateTime.now(BUSINESS_ZONE));
        eventPublisher.publishEvent(notice);
    }

    private void releaseReminderLimitOnRollback(String reminderKey, String reminderToken) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_ROLLED_BACK) {
                    try {
                        stringRedisTemplate.execute(RELEASE_REMINDER_LIMIT, List.of(reminderKey), reminderToken);
                    } catch (DataAccessException ex) {
                        log.warn("事务已回滚，催单限频记录将在到期后清除，键：{}", reminderKey, ex);
                    }
                }
            }
        });
    }

    /**
     * 取消订单
     * @param id
     */
    @Override
    @Transactional
    @Operation(summary = "取消订单")
    public void cancelOrder(Long id) {
        Orders order = requireOrder(id, requireUserId(), true);
        if (Orders.CANCELLED.equals(order.getStatus())) {
            return;
        }

        if (Orders.TO_BE_CONFIRMED.equals(order.getStatus()) && Orders.PAID.equals(order.getPayStatus())
                && Orders.SIMULATED_PAYMENT.equals(order.getPayMethod())) {
            order.setPayStatus(Orders.REFUND);
        } else if (!Orders.PENDING_PAYMENT.equals(order.getStatus()) || !Orders.UN_PAID.equals(order.getPayStatus())) {
            throw new OrderBusinessException("当前订单无法自助取消，请联系商家");
        }

        order.setStatus(Orders.CANCELLED);
        order.setCancelReason("用户取消");
        order.setCancelTime(LocalDateTime.now(BUSINESS_ZONE));
        orderMapper.updateCancellation(order);
    }

    /**
     * 重新下单
     * @param id
     */
    @Override
    @Transactional
    @Operation(summary = "再来一单")
    public void repeatOrder(Long id) {
        Long userId = requireUserId();
        Orders order = requireOrder(id, userId, false);
        List<OrderDetail> details = orderDetailMapper.listByOrderIds(List.of(order.getId()));
        if (details.isEmpty()) {
            throw new OrderBusinessException("该订单暂无可重新添加的商品");
        }

        LocalDateTime createTime = LocalDateTime.now();
        List<Long> setmealIds = details.stream().map(OrderDetail::getSetmealId).filter(Objects::nonNull).distinct().toList();
        Map<Long, List<DrinkOption>> drinksBySetmeal = setmealIds.isEmpty() ? Map.of()
                : setmealDrinkMapper.list(setmealIds).stream().collect(Collectors.groupingBy(DrinkOption::setmealId));
        List<ShoppingCart> items = new ArrayList<>(details.size());
        for (OrderDetail detail : details) {
            ShoppingCart cart = new ShoppingCart();
            BeanUtils.copyProperties(detail, cart, "id");
            cart.setUserId(userId);
            cart.setCreateTime(createTime);
            if (detail.getDishId() != null) {
                Dish dish = dishMapper.getById(detail.getDishId());
                if (dish == null || !StatusConstant.ENABLE.equals(dish.getStatus())) {
                    throw new OrderBusinessException(detail.getName() + "已停售，无法再来一单");
                }
                cart.setName(dish.getName());
                cart.setImage(dish.getImage());
                cart.setAmount(dish.getPrice());
            } else if (detail.getSetmealId() != null) {
                SetmealVO setmeal = setmealMapper.getById(detail.getSetmealId());
                if (setmeal == null || !StatusConstant.ENABLE.equals(setmeal.getStatus())) {
                    throw new OrderBusinessException(detail.getName() + "已停售，无法再来一单");
                }
                cart.setName(setmeal.getName());
                cart.setImage(setmeal.getImage());
                cart.setAmount(setmeal.getPrice());
                List<DrinkOption> drinks = drinksBySetmeal.get(detail.getSetmealId());
                if (drinks != null) {
                    DrinkSelection selected = DrinkOption.availableSelection(drinks, detail.getDishFlavor())
                            .orElseThrow(() -> new OrderBusinessException(detail.getName() + "的饮品已不可用，请重新选择"));
                    cart.setDishFlavor(selected.name());
                    cart.setAmount(setmeal.getPrice().add(selected.extraPrice()));
                }
            } else {
                throw new OrderBusinessException("订单包含无效商品，无法再来一单");
            }
            items.add(cart);
        }

        shoppingCartMapper.DeleteByUserId(userId);
        shoppingCartMapper.insertBatch(items);
    }

    private Long requireUserId() {
        Long userId = BaseContext.getCurrentId();
        if (userId == null) {
            throw new UserNotLoginException(MessageConstant.USER_NOT_LOGIN);
        }
        return userId;
    }

    private Orders requireOrder(Long id, Long userId, boolean lock) {
        Orders order = orderMapper.findByIdAndUser(id, userId, lock);
        if (order == null) {
            throw new OrderBusinessException(MessageConstant.ORDER_NOT_FOUND);
        }
        return order;
    }

    private void validateOrderPage(int page, int pageSize) {
        if (page < 1 || pageSize < 1 || pageSize > 100) {
            throw new OrderBusinessException("分页参数不正确");
        }
    }

    private List<OrderVO> loadOrderPageRecords(Page<Orders> orders) {
        if (orders.isEmpty()) {
            return List.of();
        }
        List<Long> orderIds = orders.stream().map(Orders::getId).toList();
        Map<Long, List<OrderDetail>> details = orderDetailMapper.listByOrderIds(orderIds).stream()
                .collect(Collectors.groupingBy(OrderDetail::getOrderId));
        return orders.stream()
                .map(order -> toOrderVO(order, details.getOrDefault(order.getId(), List.of())))
                .toList();
    }

    private OrderVO toOrderVO(Orders order, List<OrderDetail> details) {
        OrderVO result = new OrderVO();
        BeanUtils.copyProperties(order, result);
        result.setOrderDetailList(details);
        return result;
    }
}

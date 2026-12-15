package com.ease2k.service.impl;

import com.ease2k.constant.MessageConstant;
import com.ease2k.context.BaseContext;
import com.ease2k.dto.OrdersPageQueryDTO;
import com.ease2k.dto.OrdersSubmitDTO;
import com.ease2k.entity.AddressBook;
import com.ease2k.entity.Notification;
import com.ease2k.entity.OrderDetail;
import com.ease2k.entity.Orders;
import com.ease2k.entity.ShoppingCart;
import com.ease2k.exception.OrderBusinessException;
import com.ease2k.mapper.AddressBookMapper;
import com.ease2k.mapper.OrderDetailMapper;
import com.ease2k.mapper.OrderMapper;
import com.ease2k.mapper.ShoppingCartMapper;
import com.ease2k.result.PageResult;
import com.ease2k.service.NotificationService;
import com.ease2k.service.OrderPricingService;
import com.ease2k.service.OrderQueryService;
import com.ease2k.service.OrderReminderService;
import com.ease2k.service.OrderService;
import com.ease2k.vo.OrderStatisticsVO;
import com.ease2k.vo.OrderSubmitVO;
import com.ease2k.vo.OrderVO;
import com.ease2k.messaging.OrderMessages;
import com.ease2k.websocket.OrderNotice;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** 负责订单创建、支付及状态流转，对外保留统一订单接口。 */
@Service
@RequiredArgsConstructor
public class OrderServiceImpl implements OrderService {
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");
    private static final long IMMEDIATE_ORDER_TIMEOUT_MINUTES = 90;
    private static final long RESERVED_ORDER_TIMEOUT_MINUTES = 60;
    private static final int MAX_ADMIN_ORDER_REASON_LENGTH = 255;

    private final OrderMapper orderMapper;
    private final OrderDetailMapper orderDetailMapper;
    private final AddressBookMapper addressBookMapper;
    private final ShoppingCartMapper shoppingCartMapper;
    private final OrderMessages orderMessages;
    private final NotificationService notificationService;
    private final OrderPricingService pricingService;
    private final OrderQueryService queryService;
    private final OrderReminderService reminderService;

    /**
     * 订单提交
     * @param ordersSubmitDTO
     * @return
     */
    @Override
    @Transactional
    public OrderSubmitVO submitOrder(OrdersSubmitDTO ordersSubmitDTO) {
        Long userId = BaseContext.requireCurrentId();
        // 查询前校验请求 ID，按用户归属查询成功后无需再次检查主键。
        Long addressBookId = ordersSubmitDTO.getAddressBookId();
        if (addressBookId == null || addressBookId <= 0) {
            throw new OrderBusinessException(MessageConstant.ADDRESS_BOOK_IS_NULL);
        }
        AddressBook addressBook = addressBookMapper.getById(addressBookId, userId);
        if (addressBook == null) {
            throw new OrderBusinessException(MessageConstant.ADDRESS_BOOK_IS_NULL);
        }

        // 锁定本次下单的购物车条目，防止重复提交使用同一批商品
        List<ShoppingCart> shoppingCartList = shoppingCartMapper.listByUserIdForUpdate(userId);
        // Mapper 无匹配条目时返回空列表，此时拒绝下单。
        if (shoppingCartList.isEmpty()) {
            throw new OrderBusinessException(MessageConstant.SHOPPING_CART_IS_NULL);
        }

        // 跳过客户端提交的总金额和打包费，按结算时的菜单价格统一计算
        Orders orders = new Orders();
        BeanUtils.copyProperties(ordersSubmitDTO, orders, "amount", "packAmount");
        pricingService.calculateOrderAmount(shoppingCartList, orders);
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
        // 使用数据库生成的订单 ID，明细写入失败时超时任务一起回滚。
        orderMessages.created(orders);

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
     * 模拟支付
     * @param orderNumber
     */
    @Override
    @Transactional
    public void simulatePayment(String orderNumber) {
        Long userId = BaseContext.requireCurrentId();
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
        if (!checkoutTime.isBefore(order.getOrderTime().plus(OrderMessages.PAYMENT_WINDOW))) {
            throw new OrderBusinessException(MessageConstant.ORDER_PAYMENT_EXPIRED);
        }

        order.setStatus(Orders.TO_BE_CONFIRMED);
        order.setPayStatus(Orders.PAID);
        order.setPayMethod(Orders.SIMULATED_PAYMENT);
        order.setCheckoutTime(checkoutTime);
        orderMapper.updatePayment(order);
        OrderNotice notice = OrderNotice.newOrder(order, orderNumber);
        notificationService.record(Notification.NEW_ORDER, order.getId(), notice.content(), checkoutTime);
        // 在支付或催单事务中写入任务，关闭 RabbitMQ 时保留本地通知。
        orderMessages.notifyMerchant(notice);
    }

    /** 查询当前用户的历史订单。 */
    @Override
    public PageResult historyOrders(int page, int pageSize, Integer status) {
        return queryService.historyOrders(page, pageSize, status);
    }

    /** 按管理端筛选条件查询订单。 */
    @Override
    public PageResult adminOrderSearch(OrdersPageQueryDTO query) {
        return queryService.adminOrderSearch(query);
    }

    /** 查询管理端待处理订单统计。 */
    @Override
    public OrderStatisticsVO adminOrderStatistics() {
        return queryService.adminOrderStatistics();
    }

    /** 查询当前用户的订单详情。 */
    @Override
    public OrderVO orderDetail(Long id) {
        return queryService.orderDetail(id);
    }

    /** 查询管理端订单详情。 */
    @Override
    public OrderVO adminOrderDetail(Long id) {
        return queryService.adminOrderDetail(id);
    }

    /** 由催单服务统一处理行锁、限频与回滚补偿。 */
    @Override
    public void remindOrder(Long id) {
        reminderService.remindOrder(id);
    }

    /**
     * 自动完成超过配送时限的订单
     */
    @Override
    public int completeOverdueDeliveryOrders() {
        LocalDateTime now = LocalDateTime.now(BUSINESS_ZONE);
        LocalDateTime immediateCutoff = now.minusMinutes(IMMEDIATE_ORDER_TIMEOUT_MINUTES);
        LocalDateTime reservationCutoff = now.minusMinutes(RESERVED_ORDER_TIMEOUT_MINUTES);
        return orderMapper.completeOverdueDeliveryOrders(now, immediateCutoff, reservationCutoff);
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
        throw new OrderBusinessException(MessageConstant.ORDER_CONFIRM_NOT_ALLOWED);
    }

    /**
     * 管理端派送订单，将已接单的订单转为派送中。
     * @param id
     */
    @Override
    @Transactional
    public void adminDeliverOrder(Long id) {
        advancePaidDeliveryOrder(id, Orders.CONFIRMED, Orders.DELIVERY_IN_PROGRESS,
                MessageConstant.ORDER_DELIVER_NOT_ALLOWED);
    }

    /**
     * 管理端完成订单，将派送中的订单转为已完成。
     * @param id
     */
    @Override
    @Transactional
    public void adminCompleteOrder(Long id) {
        advancePaidDeliveryOrder(id, Orders.DELIVERY_IN_PROGRESS, Orders.COMPLETED,
                MessageConstant.ORDER_COMPLETE_NOT_ALLOWED);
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
            throw new OrderBusinessException(MessageConstant.ORDER_REJECT_NOT_ALLOWED);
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
            throw new OrderBusinessException(MessageConstant.ORDER_ADMIN_CANCEL_NOT_ALLOWED);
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
                throw new OrderBusinessException(MessageConstant.ORDER_REFUND_NOT_SUPPORTED);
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
            throw new OrderBusinessException(MessageConstant.ORDER_ID_INVALID);
        }
    }

    /**
     * 校验管理端订单操作原因，拒单和取消共用提示模板。
     * @param reason 原因
     * @param action 操作类型（如“拒单”、“取消”）
     * @return 去除首尾空格后的原因
     */
    private String validateAdminOrderReason(String reason, String action) {
        if (!StringUtils.hasText(reason)) {
            throw new OrderBusinessException(MessageConstant.ORDER_REASON_REQUIRED.formatted(action));
        }
        String trimmedReason = reason.strip();
        if (trimmedReason.length() > MAX_ADMIN_ORDER_REASON_LENGTH) {
            throw new OrderBusinessException(String.format(
                    Locale.ROOT, MessageConstant.ORDER_REASON_TOO_LONG, action, MAX_ADMIN_ORDER_REASON_LENGTH));
        }
        return trimmedReason;
    }

    /**
     * 取消订单
     * @param id
     */
    @Override
    @Transactional
    public void cancelOrder(Long id) {
        Orders order = queryService.requireOrder(id, BaseContext.requireCurrentId(), true);
        if (Orders.CANCELLED.equals(order.getStatus())) {
            return;
        }

        if (Orders.TO_BE_CONFIRMED.equals(order.getStatus()) && Orders.PAID.equals(order.getPayStatus())
                && Orders.SIMULATED_PAYMENT.equals(order.getPayMethod())) {
            order.setPayStatus(Orders.REFUND);
        } else if (!Orders.PENDING_PAYMENT.equals(order.getStatus()) || !Orders.UN_PAID.equals(order.getPayStatus())) {
            throw new OrderBusinessException(MessageConstant.ORDER_USER_CANCEL_NOT_ALLOWED);
        }

        order.setStatus(Orders.CANCELLED);
        order.setCancelReason("用户取消");
        order.setCancelTime(LocalDateTime.now(BUSINESS_ZONE));
        orderMapper.updateCancellation(order);
    }

    /**
     * 按当前菜单校验历史商品并重新加入购物车
     * @param id 订单 ID
     */
    @Override
    @Transactional
    public void repeatOrder(Long id) {
        Long userId = BaseContext.requireCurrentId();
        Orders order = queryService.requireOrder(id, userId, false);
        List<OrderDetail> details = orderDetailMapper.listByOrderIds(List.of(order.getId()));
        if (details.isEmpty()) {
            throw new OrderBusinessException(MessageConstant.ORDER_REPEAT_EMPTY);
        }

        LocalDateTime createTime = LocalDateTime.now();
        List<ShoppingCart> items = new ArrayList<>(details.size());
        for (OrderDetail detail : details) {
            ShoppingCart item = new ShoppingCart();
            BeanUtils.copyProperties(detail, item, "id");
            item.setUserId(userId);
            item.setCreateTime(createTime);
            items.add(item);
        }

        // 与下单保持相同的加锁顺序，所有规格校验通过后才替换原购物袋。
        shoppingCartMapper.listByUserIdForUpdate(userId);
        pricingService.refreshItems(items);

        shoppingCartMapper.DeleteByUserId(userId);
        shoppingCartMapper.insertBatch(items);
    }
}

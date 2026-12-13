package com.ease2k.service;

import com.ease2k.constant.MessageConstant;
import com.ease2k.context.BaseContext;
import com.ease2k.dto.OrdersPageQueryDTO;
import com.ease2k.entity.OrderDetail;
import com.ease2k.entity.Orders;
import com.ease2k.exception.OrderBusinessException;
import com.ease2k.mapper.OrderDetailMapper;
import com.ease2k.mapper.OrderMapper;
import com.ease2k.result.PageResult;
import com.ease2k.vo.OrderStatisticsVO;
import com.ease2k.vo.OrderVO;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** 集中处理订单分页、详情和权限范围内的查询。 */
@Service
@RequiredArgsConstructor
public class OrderQueryService {
    private static final Set<Integer> ADMIN_SEARCH_ORDER_STATUSES = Set.of(
            Orders.PENDING_PAYMENT,      // 1 待付款
            Orders.TO_BE_CONFIRMED,      // 2 待接单
            Orders.CONFIRMED,            // 3 待派送
            Orders.DELIVERY_IN_PROGRESS, // 4 派送中
            Orders.COMPLETED,            // 5 已完成
            Orders.CANCELLED             // 6 已取消
    );

    private final OrderMapper orderMapper;
    private final OrderDetailMapper orderDetailMapper;

    /**
     * 分页查询当前用户的历史订单
     * @param page
     * @param pageSize
     * @param status
     * @return
     */
    @Transactional(readOnly = true)
    public PageResult historyOrders(int page, int pageSize, Integer status) {
        Long userId = BaseContext.requireCurrentId();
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
    @Transactional(readOnly = true)
    public PageResult adminOrderSearch(OrdersPageQueryDTO query) {
        validateOrderPage(query.getPage(), query.getPageSize());
        Integer status = query.getStatus();
        if (status != null && !ADMIN_SEARCH_ORDER_STATUSES.contains(status)) {
            throw new OrderBusinessException(MessageConstant.ORDER_STATUS_ERROR);
        }
        if (query.getBeginTime() != null && query.getEndTime() != null
                && query.getBeginTime().isAfter(query.getEndTime())) {
            throw new OrderBusinessException(MessageConstant.ORDER_SEARCH_TIME_RANGE_INVALID);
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

    /** 统计管理端各待处理状态的订单量。 */
    public OrderStatisticsVO adminOrderStatistics() {
        return orderMapper.countAdminOrderStatuses();
    }

    /**
     * 查询订单详情
     * @param id
     * @return
     */
    @Transactional(readOnly = true)
    public OrderVO orderDetail(Long id) {
        Orders order = requireOrder(id, BaseContext.requireCurrentId(), false);
        return toOrderVO(order, orderDetailMapper.listByOrderIds(List.of(order.getId())));
    }

    /** 管理端按订单 ID 获取详情。 */
    @Transactional(readOnly = true)
    public OrderVO adminOrderDetail(Long id) {
        Orders order = orderMapper.findById(id);
        if (order == null) {
            throw new OrderBusinessException(MessageConstant.ORDER_NOT_FOUND);
        }
        return toOrderVO(order, orderDetailMapper.listByOrderIds(List.of(order.getId())));
    }

    /** 查询当前用户的订单，变更状态或催单时由外层事务持有行锁。 */
    public Orders requireOrder(Long id, Long userId, boolean lock) {
        Orders order = orderMapper.findByIdAndUser(id, userId, lock);
        if (order == null) {
            throw new OrderBusinessException(MessageConstant.ORDER_NOT_FOUND);
        }
        return order;
    }

    /** 限制分页大小，避免批量加载过多明细。 */
    private void validateOrderPage(int page, int pageSize) {
        if (page < 1 || pageSize < 1 || pageSize > 100) {
            throw new OrderBusinessException(MessageConstant.ORDER_PAGINATION_INVALID);
        }
    }

    /** 按订单 ID 批量读取明细，保持分页结果顺序。 */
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

    /** 组装订单及其商品明细。 */
    private OrderVO toOrderVO(Orders order, List<OrderDetail> details) {
        OrderVO result = new OrderVO();
        BeanUtils.copyProperties(order, result);
        result.setOrderDetailList(details);
        return result;
    }
}

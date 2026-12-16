package com.ease2k.mapper;

import com.ease2k.dto.OrdersPageQueryDTO;
import com.ease2k.entity.Orders;
import com.ease2k.vo.OrderOverViewVO;
import com.ease2k.vo.OrderStatisticsVO;
import com.github.pagehelper.Page;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface OrderMapper {

    /** 按自然日聚合，缺失日期由业务层补零。 */
    record DailyOrder(LocalDate day, int total, int completed, BigDecimal turnover) {
    }

    /** 按左闭右开的时间区间批量统计，避免逐日查询。 */
    List<DailyOrder> dailyOrders(@Param("begin") LocalDateTime begin, @Param("end") LocalDateTime end);

    /**
     * 插入订单
     * @param orders
     */
    void insert(Orders orders);

    /**
     * 查询订单用于支付
     * @param orderNumber
     * @param userId
     * @return
     */
    Orders findForPayment(@Param("orderNumber") String orderNumber, @Param("userId") Long userId);

    /**
     * 更新订单支付状态
     * @param orders
     */
    void updatePayment(Orders orders);

    /**
     * 分页查询当前用户的历史订单
     * @param userId
     * @param status
     * @return
     */
    Page<Orders> pageByUser(@Param("userId") Long userId, @Param("status") Integer status);

    Page<Orders> pageForAdmin(OrdersPageQueryDTO query);

    OrderStatisticsVO countAdminOrderStatuses();

    OrderOverViewVO countOrderOverview();

    /**
     * 查询订单详情
     * @param id
     * @param userId
     * @param lock 是否加锁
     * @return
     */
    Orders findByIdAndUser(@Param("id") Long id, @Param("userId") Long userId, @Param("lock") boolean lock);

    /**
     * 查询订单详情（管理端）
     * @param id
     * @return
     */
    @Select("SELECT * FROM orders WHERE id = #{id}")
    Orders findById(@Param("id") Long id);

    /**
     * 管理端接单，将已支付且待接单的订单转为待派送。
     * @param id
     * @return
     */
    int confirmPaidOrder(@Param("id") Long id);

    /**
     * 管理端派送订单，将已接单的订单转为派送中。
     * @param id
     * @return
     */
    @Select("SELECT * FROM orders WHERE id = #{id} FOR UPDATE")
    Orders findByIdForUpdate(@Param("id") Long id);

    /**
     * 更新管理端订单派送状态
     * @param order
     */
    void updateAdminDeliveryState(Orders order);

    /**
     * 更新管理端订单取消状态
     * @param order
     */
    void updateAdminCancellation(Orders order);

    /**
     * 更新订单取消状态
     * @param order
     */
    void updateCancellation(Orders order);

    /** 到期任务按订单 ID 条件更新，已支付或已取消时影响零行。 */
    int cancelUnpaidOrder(@Param("id") Long id, @Param("cutoff") LocalDateTime cutoff,
                          @Param("cancelTime") LocalDateTime cancelTime);

    /** 仅取消截止时间之前仍待付款且未支付的订单。 */
    int cancelUnpaidOrders(@Param("cutoff") LocalDateTime cutoff, @Param("cancelTime") LocalDateTime cancelTime);

    /** 锁定到期未支付订单，供逐单取消并写出生命周期事件。 */
    List<Orders> findOverdueUnpaidOrders(@Param("cutoff") LocalDateTime cutoff, @Param("limit") int limit);

    int completeOverdueDeliveryOrders(@Param("completionTime") LocalDateTime completionTime,
                                      @Param("immediateCutoff") LocalDateTime immediateCutoff,
                                      @Param("reservationCutoff") LocalDateTime reservationCutoff);

    /** 锁定一批到期订单，供逐单状态事件与完成更新共同提交。 */
    List<Orders> findOverdueDeliveryOrders(@Param("immediateCutoff") LocalDateTime immediateCutoff,
                                           @Param("reservationCutoff") LocalDateTime reservationCutoff,
                                           @Param("limit") int limit);

    /** 仍满足到期条件时才完成订单，避免覆盖并发状态变化。 */
    int completeOverdueDeliveryOrder(@Param("id") Long id, @Param("completionTime") LocalDateTime completionTime,
                                     @Param("immediateCutoff") LocalDateTime immediateCutoff,
                                     @Param("reservationCutoff") LocalDateTime reservationCutoff);

    /** 当日订单总数、完成数和已完成订单营业额。 */
    record BusinessOrderSummary(int total, int completed, BigDecimal turnover) {
    }

    /** 按左闭右开的下单时间区间一次统计运营指标。 */
    BusinessOrderSummary businessSummary(@Param("begin") LocalDateTime begin, @Param("end") LocalDateTime end);
}

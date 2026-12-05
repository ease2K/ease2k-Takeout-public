package com.ease2k.mapper;

import com.ease2k.dto.OrdersPageQueryDTO;
import com.ease2k.entity.Orders;
import com.ease2k.vo.OrderOverViewVO;
import com.ease2k.vo.OrderStatisticsVO;
import com.github.pagehelper.Page;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Mapper
public interface OrderMapper {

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

    /**
     * 根据订单状态和时间查询订单
     * @param status
     * @param orderTime
     * @return
     */
    @Select("SELECT * FROM orders WHERE status = #{status} AND order_time < #{orderTime}")
    List<Orders> getByStatusAndTimeLT(@Param("status") Integer status,
                                     @Param("orderTime") LocalDateTime orderTime);

    int cancelUnpaidOrder(@Param("id") Long id, @Param("cutoff") LocalDateTime cutoff,
                          @Param("cancelTime") LocalDateTime cancelTime);

    int completeOverdueDeliveryOrders(@Param("completionTime") LocalDateTime completionTime,
                                      @Param("immediateCutoff") LocalDateTime immediateCutoff,
                                      @Param("reservationCutoff") LocalDateTime reservationCutoff);

    /**
     * 查询指定时间范围内的订单总金额
     *
     * @param map
     * @return
     */
    double sumbyDay(Map<String, Object> map);

    /**
     * 统计指定下单时间范围内的订单数。
     *
     * @param beginTime 查询起始时刻（含）
     * @param endTime 查询结束时刻（不含）
     * @param status 订单状态，传入 null 时统计所有状态
     * @return 符合条件的订单数
     */
    int countOrders(@Param("beginTime") LocalDateTime beginTime,
                    @Param("endTime") LocalDateTime endTime,
                    @Param("status") Integer status);
}

package com.ease2k.mapper;

import com.ease2k.dto.GoodsSalesDTO;
import com.ease2k.entity.OrderDetail;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface OrderDetailMapper {

    /**
     * 批量插入订单明细
     * @param orderDetailList
     */
    void insertBatch(List<OrderDetail> orderDetailList);

    List<OrderDetail> listByOrderIds(@Param("orderIds") List<Long> orderIds);

    /**
     * 按指定订单状态统计销量，返回套餐和单品合计排名的前十项。
     */
    List<GoodsSalesDTO> listSalesTop10(@Param("beginTime") LocalDateTime beginTime,
                                      @Param("endTime") LocalDateTime endTime,
                                      @Param("status") Integer status);

    List<GoodsSalesDTO> listMenuSales(@Param("beginTime") LocalDateTime beginTime,
                                    @Param("endTime") LocalDateTime endTime,
                                    @Param("status") Integer status);
}

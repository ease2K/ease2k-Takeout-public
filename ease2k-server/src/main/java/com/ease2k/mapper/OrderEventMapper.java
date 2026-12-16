package com.ease2k.mapper;

import com.ease2k.vo.OrderEventVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface OrderEventMapper {
    /** 仅返回指定订单的脱敏状态事件。 */
    List<OrderEventVO> listByOrderId(@Param("orderId") Long orderId);

    /** 由 Kafka 历史消费者幂等写入一条状态变化。 */
    int insert(@Param("eventId") String eventId, @Param("orderId") Long orderId,
               @Param("type") String type, @Param("fromStatus") Integer fromStatus,
               @Param("toStatus") Integer toStatus, @Param("occurredAt") java.time.LocalDateTime occurredAt,
               @Param("payload") String payload);
}

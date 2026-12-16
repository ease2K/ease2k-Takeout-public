package com.ease2k.service;

import com.ease2k.context.BaseContext;
import com.ease2k.mapper.OrderEventMapper;
import com.ease2k.vo.OrderEventVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/** 先验证订单归属，再返回不包含消息载荷的状态时间线。 */
@Service
@RequiredArgsConstructor
public class OrderEventQueryService {
    private final com.ease2k.messaging.MessagingProperties settings;
    private final OrderQueryService orders;
    private final OrderEventMapper events;

    /** 默认关闭时兼容未安装消息表的旧库。 */
    private List<OrderEventVO> timeline(Long id) {
        return settings.accepts(com.ease2k.message.MessageEnvelope.Destination.KAFKA)
                ? events.listByOrderId(id) : List.of();
    }

    /** 当前顾客只能读取本人订单的事件记录。 */
    public List<OrderEventVO> userTimeline(Long id) {
        orders.requireOrder(id, BaseContext.requireCurrentId(), false);
        return timeline(id);
    }

    /** 管理端权限由控制器的订单权限注解统一校验。 */
    public List<OrderEventVO> adminTimeline(Long id) {
        orders.adminOrderDetail(id);
        return timeline(id);
    }
}

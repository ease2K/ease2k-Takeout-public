package com.ease2k.vo;

import java.time.LocalDateTime;

/** 订单时间线仅包含状态变化和发生时间。 */
public record OrderEventVO(Long id, String eventType, Integer fromStatus, Integer toStatus,
                           LocalDateTime occurredAt) {
}

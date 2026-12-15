package com.ease2k.messaging;

import com.ease2k.message.MessageEnvelope.Destination;
import com.ease2k.message.OutboxMessage;

interface MessagePublisher {
    /** 每个发布器只领取对应中间件的消息。 */
    Destination type();

    /** 收到中间件成功确认后才返回，无法路由也视为失败。 */
    void publish(OutboxMessage row) throws Exception;
}

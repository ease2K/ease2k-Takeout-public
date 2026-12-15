package com.ease2k.message;

import lombok.Data;
import com.ease2k.message.MessageEnvelope.Destination;

/** 只映射投递时需要的列，租约由数据库校验。 */
@Data
public class OutboxMessage {
    private Long id;
    private String messageId;
    private Destination destinationType;
    private String destination;
    private String routingKey;
    private String payload;
    private int retryCount;
    private String claimToken;
}

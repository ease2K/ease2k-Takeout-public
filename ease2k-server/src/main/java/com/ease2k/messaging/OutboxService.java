package com.ease2k.messaging;

import com.ease2k.message.MessageEnvelope;
import com.ease2k.message.MessageEnvelope.Destination;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;

@RequiredArgsConstructor
public class OutboxService {
    private static final int MAX_BYTES = 256 * 1024;
    private final OutboxMapper mapper;
    private final MessagingProperties settings;
    private final JsonMapper json;

    /** 强制加入业务事务，避免调用方只提交消息。 */
    @Transactional(propagation = Propagation.MANDATORY)
    public void save(MessageEnvelope message, Destination type, String target, String key) {
        if (!settings.accepts(type) || invalid(target) || invalid(key)) {
            throw new IllegalArgumentException("消息目标未启用或路由不合法");
        }
        String body = json.writeValueAsString(message);
        if (body.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            throw new IllegalArgumentException("消息超过 256 KiB");
        }
        mapper.insert(message, type, target, key, body);
    }

    /** 同组去重与数据库回调共用事务，调用方在方法提交后再确认消费。 */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean consume(String group, String body, Consumer<MessageEnvelope> action) {
        if (invalid(group) || body == null || body.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            throw new IllegalArgumentException("消费组或消息大小不合法");
        }
        MessageEnvelope message = json.readValue(body, MessageEnvelope.class);
        if (message == null) throw new IllegalArgumentException("消息不能为空");
        try {
            mapper.record(group, message);
        } catch (DuplicateKeyException duplicate) {
            return false;
        }
        action.accept(message);
        return true;
    }

    /** 名称长度与消息表列保持一致。 */
    private static boolean invalid(String value) {
        return value == null || value.isBlank() || value.length() > 128;
    }
}

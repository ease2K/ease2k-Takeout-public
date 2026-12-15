package com.ease2k.messaging;

import com.ease2k.message.MessageEnvelope;
import com.ease2k.message.MessageEnvelope.Destination;
import com.ease2k.message.OutboxMessage;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface OutboxMapper {
    /** 只插入待发送记录，不在业务事务内连接中间件。 */
    void insert(@Param("m") MessageEnvelope message, @Param("type") Destination type,
                @Param("target") String target, @Param("key") String key, @Param("json") String json);

    /** 跳过其他发布者已经锁定的记录。 */
    OutboxMessage lockNext(@Param("type") Destination type);

    /** 为本次投递分配唯一租约。 */
    int claim(@Param("row") OutboxMessage row, @Param("seconds") int seconds);

    /** 成功、失败和超时均检查原令牌，拒绝过期回调。 */
    int finish(@Param("row") OutboxMessage row, @Param("status") int status,
               @Param("delay") int delay, @Param("error") String error);

    /** 同组重复处理由唯一索引拦截。 */
    void record(@Param("group") String group, @Param("m") MessageEnvelope message);
}

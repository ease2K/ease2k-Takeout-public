package com.ease2k.messaging;

import com.ease2k.message.MessageEnvelope;
import com.ease2k.vo.RealtimeStatsVO;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

import java.time.ZoneId;
import java.util.List;

/** Redis 实时统计通过 Lua 按事件 ID 去重后原子累计。 */
@Service
@RequiredArgsConstructor
public class RealtimeStatsService {
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final DefaultRedisScript<Long> APPLY = new DefaultRedisScript<>("""
            if redis.call('SISMEMBER', KEYS[1], ARGV[1]) == 1 then return 0 end
            local items = cjson.decode(ARGV[3])
            redis.call('HINCRBY', KEYS[2], ARGV[4], 1)
            if ARGV[4] == 'completedOrders' then
              redis.call('HINCRBY', KEYS[2], 'turnoverFen', ARGV[2])
              for _, item in ipairs(items) do
                redis.call('ZINCRBY', KEYS[3], item.quantity, item.sku)
                redis.call('HSET', KEYS[4], item.sku, item.name)
              end
            end
            redis.call('SADD', KEYS[1], ARGV[1])
            for _, key in ipairs(KEYS) do redis.call('EXPIREAT', key, ARGV[5]) end
            return 1
            """, Long.class);
    private final StringRedisTemplate redis;
    private final JsonMapper json;

    /** 同一天所有键落在同一槽位，去重集合与指标同时过期。 */
    private static List<String> keys(java.time.LocalDate day) {
        String prefix = "takeout:stats:{" + day + "}:";
        return List.of(prefix + "events", prefix + "daily", prefix + "items", prefix + "names");
    }

    /** 按上海事件日期归集，只有完成订单才计入营业额和销量。 */
    public void apply(MessageEnvelope event) {
        String counter = switch (event.messageType()) {
            case "ORDER_CREATED" -> "createdOrders";
            case "ORDER_COMPLETED" -> "completedOrders";
            case "ORDER_CANCELLED", "ORDER_REJECTED" -> "cancelledOrders";
            default -> null;
        };
        if (counter == null) return;
        var day = event.occurredAt().atZone(ZONE).toLocalDate();
        long expiry = day.plusDays(8).atStartOfDay(ZONE).toEpochSecond();
        if (expiry <= java.time.Instant.now().getEpochSecond()) return;
        Object items = event.payload().getOrDefault("items", List.of());
        redis.execute(APPLY, keys(day), event.eventId(), String.valueOf(event.payload().get("amountFen")),
                json.writeValueAsString(items), counter, Long.toString(expiry));
    }

    /** 商品名独立保存，改名后仍按同一 SKU 排名。 */
    public RealtimeStatsVO today() {
        var day = java.time.LocalDate.now(ZONE);
        var keys = keys(day);
        var values = redis.opsForHash().entries(keys.get(1));
        var rankings = redis.opsForZSet().reverseRangeWithScores(keys.get(2), 0, 9);
        var items = new java.util.ArrayList<RealtimeStatsVO.SalesItem>();
        if (rankings != null && !rankings.isEmpty()) {
            var names = redis.<String, String>opsForHash().multiGet(keys.get(3),
                    rankings.stream().map(row -> row.getValue()).toList());
            for (var row : rankings) {
                items.add(new RealtimeStatsVO.SalesItem(row.getValue(), names.get(items.size()),
                        row.getScore().longValue()));
            }
        }
        return RealtimeStatsVO.from(day, values, items);
    }
}

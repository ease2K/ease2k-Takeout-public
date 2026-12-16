package com.ease2k.vo;

import java.time.LocalDate;
import java.util.List;

/** Kafka 消费后的今日最终一致经营快照。 */
public record RealtimeStatsVO(LocalDate businessDate, long createdOrders, long completedOrders,
                              long cancelledOrders, long turnoverFen, List<SalesItem> topSales) {
    /** Redis 尚未积累数据时仍返回稳定的空快照。 */
    public static RealtimeStatsVO from(LocalDate day, java.util.Map<Object, Object> values, List<SalesItem> items) {
        if (items == null) items = List.of();
        return new RealtimeStatsVO(day,
                number(values.get("createdOrders")), number(values.get("completedOrders")),
                number(values.get("cancelledOrders")), number(values.get("turnoverFen")), items);
    }

    private static long number(Object value) {
        return value instanceof Number n ? n.longValue() : value == null ? 0 : Long.parseLong(value.toString());
    }

    public record SalesItem(String sku, String name, long quantity) {
    }
}

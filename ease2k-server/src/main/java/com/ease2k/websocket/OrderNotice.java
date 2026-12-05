package com.ease2k.websocket;

import com.ease2k.entity.Orders;

public record OrderNotice(int type, String orderId, String content) {

    public static OrderNotice newOrder(Orders order, String orderNumber) {
        return new OrderNotice(1, order.getId().toString(), "您有一笔新订单，订单号：" + orderNumber);
    }

    public static OrderNotice reminder(Orders order) {
        return new OrderNotice(2, order.getId().toString(), "顾客正在催单，订单号：" + order.getNumber());
    }
}

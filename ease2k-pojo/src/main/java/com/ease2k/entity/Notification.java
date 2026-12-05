package com.ease2k.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class Notification {

    public static final int NEW_ORDER = 1;
    public static final int ORDER_REMINDER = 4;

    private Long id;
    private Integer type;
    private Long orderId;
    private String content;
    private LocalDateTime createTime;
}

package com.ease2k.constant;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/**
 * 门店营业状态校验提示。
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class ShopStatusMessageConstant {
    public static final String INVALID = "营业状态只能为 0 或 1";
    // 明确打烊与暂时无法读取状态分别提示。
    public static final String CLOSED = "本店已打烊，暂时无法下单";
    public static final String UNAVAILABLE = "暂时无法确认营业状态，请稍后重试";
}

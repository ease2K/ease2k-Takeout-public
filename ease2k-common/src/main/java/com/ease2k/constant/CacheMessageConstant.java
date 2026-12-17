package com.ease2k.constant;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/**
 * 缓存回源保护的对外提示。
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class CacheMessageConstant {
    // 并发许可耗尽或等待中断时返回相同提示。
    public static final String BUSY = "系统繁忙，请稍后重试";
}

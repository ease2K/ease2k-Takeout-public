package com.ease2k.exception;

import com.ease2k.constant.CacheMessageConstant;

/**
 * 缓存回源暂时没有可用容量。
 */
public class CacheBusyException extends BaseException {
    /**
     * 使用统一繁忙提示，避免暴露内部容量。
     */
    public CacheBusyException() {
        super(CacheMessageConstant.BUSY);
    }
}

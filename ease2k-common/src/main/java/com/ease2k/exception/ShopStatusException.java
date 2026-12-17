package com.ease2k.exception;

/**
 * 门店未营业或无法确认营业状态。
 */
public class ShopStatusException extends BaseException {
    /**
     * 指定营业检查失败原因。
     * @param message 门店状态提示
     */
    public ShopStatusException(String message) {
        super(message);
    }
}

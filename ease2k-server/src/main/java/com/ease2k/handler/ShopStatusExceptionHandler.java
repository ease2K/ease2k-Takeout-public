package com.ease2k.handler;

import com.ease2k.exception.ShopStatusException;
import com.ease2k.result.Result;
import org.springframework.core.annotation.Order;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 在全局业务异常兜底前处理门店营业检查失败。
 */
@RestControllerAdvice
@Order(0)
public class ShopStatusExceptionHandler {
    /**
     * 保留现有业务失败响应格式。
     * @param exception 营业状态异常
     * @return 营业状态提示
     */
    @ExceptionHandler
    public Result<Void> unavailable(ShopStatusException exception) {
        return Result.error(exception.getMessage());
    }
}

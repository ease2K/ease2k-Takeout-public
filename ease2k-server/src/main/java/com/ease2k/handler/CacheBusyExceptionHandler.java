package com.ease2k.handler;

import com.ease2k.exception.CacheBusyException;
import com.ease2k.result.Result;
import org.springframework.core.annotation.Order;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 在全局业务异常兜底前处理回源限流。
 */
@RestControllerAdvice
@Order(0)
public class CacheBusyExceptionHandler {
    /**
     * 保留现有业务失败响应格式。
     * @param exception 回源繁忙异常
     * @return 可重试的业务提示
     */
    @ExceptionHandler
    public Result<Void> busy(CacheBusyException exception) {
        return Result.error(exception.getMessage());
    }
}

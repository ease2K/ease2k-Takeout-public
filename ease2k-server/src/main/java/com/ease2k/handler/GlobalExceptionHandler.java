package com.ease2k.handler;

import com.ease2k.constant.MessageConstant;
import com.ease2k.exception.AdminAccessForbiddenException;
import com.ease2k.exception.BaseException;
import com.ease2k.exception.EmployeeDeletionForbiddenException;
import com.ease2k.result.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.sql.SQLIntegrityConstraintViolationException;

/**
 * 全局异常处理器，处理项目中抛出的业务异常
 */
@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandler {

    /**
     * 捕获业务异常
     *
     * @param ex
     * @return
     */
    @ExceptionHandler
    public Result exceptionHandler(BaseException ex) {
        // 业务拒绝由接口反馈，日志仅记录类型，避免带出请求内容。
        log.debug("业务请求未通过：{}", ex.getClass().getSimpleName());
        return Result.error(ex.getMessage());
    }

    @ExceptionHandler
    @ResponseStatus(HttpStatus.FORBIDDEN)
    public Result<Void> exceptionHandler(EmployeeDeletionForbiddenException ex) {
        return Result.error(ex.getMessage());
    }

    @ExceptionHandler
    @ResponseStatus(HttpStatus.FORBIDDEN)
    public Result<Void> exceptionHandler(AdminAccessForbiddenException ex) {
        return Result.error(ex.getMessage());
    }

    @ExceptionHandler
    @ResponseStatus(HttpStatus.CONTENT_TOO_LARGE)
    public Result<Void> exceptionHandler(MaxUploadSizeExceededException ex) {
        return Result.error("图片大小不能超过 5 MB");
    }

    /** 使用 Spring 翻译后的重复键异常，不依赖数据库错误文本。 */
    @ExceptionHandler(DuplicateKeyException.class)
    public Result<Void> duplicateKey() {
        return Result.error(MessageConstant.DATA_ALREADY_EXISTS);
    }

    /** 其他完整性约束错误不回显数据库内容。 */
    @ExceptionHandler(SQLIntegrityConstraintViolationException.class)
    public Result<Void> integrityViolation() {
        return Result.error(MessageConstant.UNKNOWN_ERROR);
    }
}

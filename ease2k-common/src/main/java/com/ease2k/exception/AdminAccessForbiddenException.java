package com.ease2k.exception;

/** 表示当前员工已登录，但没有访问目标管理接口的权限。 */
public class AdminAccessForbiddenException extends BaseException {
    /** 创建统一处理的权限拒绝异常。 */
    public AdminAccessForbiddenException(String message) {
        super(message);
    }
}

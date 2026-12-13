package com.ease2k.context;

import com.ease2k.constant.MessageConstant;
import com.ease2k.exception.UserNotLoginException;

public class BaseContext {

    public static ThreadLocal<Long> threadLocal = new ThreadLocal<>();

    public static void setCurrentId(Long id) {
        threadLocal.set(id);
    }

    public static Long getCurrentId() {
        return threadLocal.get();
    }

    /** 需要登录的顾客业务共用此入口。 */
    public static Long requireCurrentId() {
        return requireCurrentId(MessageConstant.USER_NOT_LOGIN);
    }

    /** 仅在上下文为空时使用对应端的未登录提示。 */
    public static Long requireCurrentId(String message) {
        Long id = getCurrentId();
        if (id == null) {
            throw new UserNotLoginException(message);
        }
        return id;
    }

    public static void removeCurrentId() {
        threadLocal.remove();
    }

}

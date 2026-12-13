package com.ease2k.authorization;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** 声明管理端控制器或接口所需的权限。 */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
public @interface RequiresAdminPermission {
    /** 返回访问接口所需的权限类型。 */
    AdminPermission value();
}

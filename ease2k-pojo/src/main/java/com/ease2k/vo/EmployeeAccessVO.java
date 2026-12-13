package com.ease2k.vo;

import java.util.List;

/** 返回当前登录员工的管理员身份和业务权限。 */
public record EmployeeAccessVO(boolean admin, List<String> permissions) {
}

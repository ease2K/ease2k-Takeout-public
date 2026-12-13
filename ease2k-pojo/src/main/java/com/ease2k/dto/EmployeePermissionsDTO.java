package com.ease2k.dto;

import java.util.List;

/** 接收需要授予员工的业务权限代码列表。 */
public record EmployeePermissionsDTO(List<String> permissions) {
}

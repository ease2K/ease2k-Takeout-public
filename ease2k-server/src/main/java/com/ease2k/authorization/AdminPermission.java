package com.ease2k.authorization;

import com.ease2k.entity.Employee;
import com.ease2k.exception.BaseException;

import java.util.Arrays;
import java.util.List;

public enum AdminPermission {
    ACCOUNT(0),
    ADMIN(0),
    DASHBOARD(1),
    ORDERS(2),
    CATALOG(4),
    REPORTS(8),
    SHOP_STATUS(16);

    private static final String ADMIN_USERNAME = "admin";
    private final int bit;

    AdminPermission(int bit) {
        this.bit = bit;
    }

    public static boolean isAdministrator(String username) {
        return ADMIN_USERNAME.equalsIgnoreCase(username);
    }

    public boolean allows(Employee employee) {
        if (employee == null) {
            return false;
        }
        return this == ACCOUNT
                || isAdministrator(employee.getUsername())
                || (bit != 0 && employee.getPermissionMask() != null && (employee.getPermissionMask() & bit) != 0);
    }

    public static List<String> businessPermissionsOf(Employee employee) {
        return Arrays.stream(values())
                .filter(permission -> permission.bit != 0 && permission.allows(employee))
                .map(Enum::name)
                .toList();
    }

    public static int maskOf(List<String> permissions) {
        if (permissions == null) {
            throw new BaseException("请提交权限列表，清空权限时提交空列表");
        }
        int mask = 0;
        for (String code : permissions) {
            AdminPermission permission;
            try {
                permission = code == null ? null : valueOf(code);
            } catch (IllegalArgumentException ex) {
                throw new BaseException("存在无效的员工权限");
            }
            if (permission == null || permission.bit == 0) {
                throw new BaseException("存在无效的员工权限");
            }
            mask |= permission.bit;
        }
        return mask;
    }
}

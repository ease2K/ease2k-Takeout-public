package com.ease2k.authorization;

import com.ease2k.constant.MessageConstant;
import com.ease2k.entity.Employee;
import com.ease2k.exception.BaseException;

import java.util.Arrays;
import java.util.List;

/** 将普通员工业务权限映射为位掩码，并单独识别内置管理员。 */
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

    /** 判断账号名是否为内置管理员。 */
    public static boolean isAdministrator(String username) {
        return ADMIN_USERNAME.equalsIgnoreCase(username);
    }

    /** 判断员工是否拥有当前权限，内置管理员始终拥有业务权限。 */
    public boolean allows(Employee employee) {
        if (employee == null) {
            return false;
        }
        return this == ACCOUNT
                || isAdministrator(employee.getUsername())
                || (bit != 0 && employee.getPermissionMask() != null && (employee.getPermissionMask() & bit) != 0);
    }

    /** 返回员工当前拥有的业务权限，不包含账号管理等特殊权限。 */
    public static List<String> businessPermissionsOf(Employee employee) {
        return Arrays.stream(values())
                .filter(permission -> permission.bit != 0 && permission.allows(employee))
                .map(Enum::name)
                .toList();
    }

    /** 将权限代码转换为掩码，空列表表示清空权限。 */
    public static int maskOf(List<String> permissions) {
        // 空列表表示清空权限，缺少列表时需要提示调用方重新提交。
        if (permissions == null) {
            throw new BaseException(MessageConstant.EMPLOYEE_PERMISSIONS_REQUIRED);
        }
        int mask = 0;
        for (String code : permissions) {
            AdminPermission permission;
            try {
                permission = code == null ? null : valueOf(code);
            } catch (IllegalArgumentException ex) {
                throw new BaseException(MessageConstant.EMPLOYEE_PERMISSION_INVALID);
            }
            if (permission == null || permission.bit == 0) {
                throw new BaseException(MessageConstant.EMPLOYEE_PERMISSION_INVALID);
            }
            mask |= permission.bit;
        }
        return mask;
    }
}

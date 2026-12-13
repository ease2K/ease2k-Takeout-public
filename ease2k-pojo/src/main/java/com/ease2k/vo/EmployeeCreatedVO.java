package com.ease2k.vo;

/** 返回新员工仅可查看一次的初始密码。 */
public record EmployeeCreatedVO(String initialPassword) {
    /** 避免调试日志意外打印初始密码。 */
    @Override
    public String toString() {
        return "EmployeeCreatedVO[initialPassword=****]";
    }
}

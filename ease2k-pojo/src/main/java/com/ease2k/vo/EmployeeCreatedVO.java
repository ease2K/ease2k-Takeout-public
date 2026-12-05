package com.ease2k.vo;

public record EmployeeCreatedVO(String initialPassword) {
    @Override
    public String toString() {
        return "EmployeeCreatedVO[initialPassword=****]";
    }
}

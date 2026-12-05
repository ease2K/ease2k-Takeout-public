package com.ease2k.vo;

import java.util.List;

public record EmployeeAccessVO(boolean admin, List<String> permissions) {
}

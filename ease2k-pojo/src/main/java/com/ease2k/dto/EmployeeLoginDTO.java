package com.ease2k.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;

@Data
@Schema(description = "管理端员工登录请求")
public class EmployeeLoginDTO implements Serializable {

    @Schema(description = "员工登录用户名", requiredMode = Schema.RequiredMode.REQUIRED)
    private String username;

    @Schema(description = "员工登录密码", format = "password", accessMode = Schema.AccessMode.WRITE_ONLY,
            requiredMode = Schema.RequiredMode.REQUIRED)
    private String password;

}

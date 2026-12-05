package com.ease2k.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "员工登录成功后返回的员工信息和令牌")
public class EmployeeLoginVO implements Serializable {

    @Schema(description = "员工 ID")
    private Long id;

    @Schema(description = "员工登录用户名")
    private String userName;

    @Schema(description = "员工姓名")
    private String name;

    @Schema(description = "管理端 JWT 令牌，调用受保护的管理端接口时放在请求头中")
    private String token;

}

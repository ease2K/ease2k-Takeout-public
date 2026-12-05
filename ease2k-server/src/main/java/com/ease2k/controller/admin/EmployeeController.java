package com.ease2k.controller.admin;

import com.ease2k.config.OpenApiConfiguration;
import com.ease2k.constant.JwtClaimsConstant;
import com.ease2k.dto.EmployeeDTO;
import com.ease2k.dto.EmployeeLoginDTO;
import com.ease2k.dto.EmployeePageQueryDTO;
import com.ease2k.dto.PasswordEditDTO;
import com.ease2k.entity.Employee;
import com.ease2k.properties.JwtProperties;
import com.ease2k.result.PageResult;
import com.ease2k.result.Result;
import com.ease2k.service.EmployeeService;
import com.ease2k.utils.JwtUtil;
import com.ease2k.vo.EmployeeLoginVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

/**
 * 员工管理
 */
@RestController
@RequestMapping("/admin/employee")
@Tag(name = "员工相关接口", description = "管理端员工登录与退出")
@Slf4j
public class  EmployeeController {

    @Autowired
    private EmployeeService employeeService;
    @Autowired
    private JwtProperties jwtProperties;

    /**
     * 登录
     *
     * @param employeeLoginDTO
     * @return
     */
    @PostMapping("/login")
    @Operation(summary = "员工登录", description = "校验员工用户名和密码，成功后返回员工信息和管理端 JWT 令牌")
    public Result<EmployeeLoginVO> login(@RequestBody EmployeeLoginDTO employeeLoginDTO) {
        log.info("员工登录，用户名：{}", employeeLoginDTO.getUsername());

        Employee employee = employeeService.login(employeeLoginDTO);

        //登录成功后，生成jwt令牌
        Map<String, Object> claims = new HashMap<>();
        claims.put(JwtClaimsConstant.EMP_ID, employee.getId());
        String token = JwtUtil.createJWT(
                jwtProperties.getAdminSecretKey(),
                jwtProperties.getAdminTtl(),
                claims);

        EmployeeLoginVO employeeLoginVO = EmployeeLoginVO.builder()
                .id(employee.getId())
                .userName(employee.getUsername())
                .name(employee.getName())
                .token(token)
                .build();

        return Result.success(employeeLoginVO);
    }

    /**
     * 退出
     *
     * @return
     */
    @PostMapping("/logout")
    @Operation(summary = "员工退出", description = "校验管理端 JWT 令牌，退出成功后由客户端清除本地令牌",
            security = @SecurityRequirement(name = OpenApiConfiguration.ADMIN_TOKEN_SCHEME))
    @ApiResponse(responseCode = "200", description = "退出成功")
    @ApiResponse(responseCode = "401", description = "管理端令牌缺失、无效或已过期", content = @Content)
    public Result<String> logout() {
        return Result.success();
    }

    /**
     * 修改密码
     * @param request
     * @return
     */
    @PutMapping("/editPassword")
    @Operation(summary = "修改密码", description = "校验当前员工的旧密码并修改本人密码",
            security = @SecurityRequirement(name = OpenApiConfiguration.ADMIN_TOKEN_SCHEME))
    public Result<Void> editPassword(@RequestBody PasswordEditDTO request) {
        employeeService.editPassword(request);
        return Result.success();
    }

    /**
     * 新增员工
     *
     * @param employeeDTO
     * @return
     */
    @PostMapping
    @Operation(summary = "新增员工", description = "新增员工信息")
    public Result save(@RequestBody EmployeeDTO employeeDTO) {
        log.info("新增员工：{}", employeeDTO);
        employeeService.save(employeeDTO);
        return Result.success();
    }

    /**
     * 员工分页查询
     *
     * @param employeePageQueryDTO
     * @return
     */
    @GetMapping("/page")
    @Operation(summary = "员工分页查询", description = "分页查询员工信息")
    public Result<PageResult> page(EmployeePageQueryDTO employeePageQueryDTO) {
        log.info("员工分页查询：{}", employeePageQueryDTO);
        PageResult pageResult = employeeService.pageQuery(employeePageQueryDTO);
        return Result.success(pageResult);
    }

    /**
     * 启用或禁用员工账号
     *
     * @param status
     * @param id
     * @return
     */
    @PostMapping("/status/{status}")
    @Operation(summary = "启用或禁用员工账号", description = "启用或禁用员工账号")
    public Result startOrStop(@PathVariable Integer status, Long id) {
        log.info("启用或禁用员工账号，状态：{}，id：{}", status, id);
        employeeService.startOrStop(status, id);
        return Result.success();
    }

    /**
     * 根据id查询员工信息
     * @param id
     * @return
     */
    @GetMapping("/{id}")
    @Operation(summary = "根据id查询员工信息", description = "根据员工id查询员工信息")
    public Result<Employee> getById(@PathVariable Long id) {
        log.info("根据id查询员工信息，id：{}", id);
        Employee employee = employeeService.getById(id);
        return Result.success(employee);
    }

    /**
     * 删除员工
     * @param id
     */
    @DeleteMapping("/{id}")
    @Operation(summary = "删除员工", description = "仅内置管理员可以永久删除普通员工",
            security = @SecurityRequirement(name = OpenApiConfiguration.ADMIN_TOKEN_SCHEME))
    @ApiResponse(responseCode = "401", description = "管理端令牌无效或账号未启用", content = @Content)
    @ApiResponse(responseCode = "403", description = "只有内置管理员可以删除员工")
    public Result<Void> deleteById(@PathVariable Long id) {
        employeeService.deleteById(id);
        log.info("已删除员工，id：{}", id);
        return Result.success();
    }

    /**
     * 修改员工信息
     * @param employeeDTO
     * @return
     */
    @PutMapping
    @Operation(summary = "修改员工信息", description = "修改员工信息")
    public Result update(@RequestBody EmployeeDTO employeeDTO) {
        log.info("修改员工信息：{}", employeeDTO);
        employeeService.update(employeeDTO);
        return Result.success();
    }
}

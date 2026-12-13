package com.ease2k.service;

import com.ease2k.dto.EmployeeDTO;
import com.ease2k.dto.EmployeeLoginDTO;
import com.ease2k.dto.EmployeePageQueryDTO;
import com.ease2k.dto.PasswordEditDTO;
import com.ease2k.entity.Employee;
import com.ease2k.result.PageResult;

import java.util.List;

public interface EmployeeService {

    /**
     * 员工登录
     * @param employeeLoginDTO
     * @return
     */
    Employee login(EmployeeLoginDTO employeeLoginDTO);

    /**
     * 修改密码
     * @param request
     */
    void editPassword(PasswordEditDTO request);

    /** 查询启用账号的授权信息，供 HTTP 和 WebSocket 校验。 */
    Employee getEnabledAccess(Long id);

    /** 查询指定员工的业务权限代码。 */
    List<String> getPermissions(Long id);

    /** 更新指定员工的业务权限代码。 */
    void updatePermissions(Long id, List<String> permissions);

    /**
     * 新增员工并返回一次性展示的初始密码。数据库保存哈希。
     */
    String save(EmployeeDTO employeeDTO);

    /**
     * 员工分页查询
     * @param employeePageQueryDTO
     * @return
     */
    PageResult pageQuery(EmployeePageQueryDTO employeePageQueryDTO);

    /**
     * 启用或禁用员工账号
     * @param status
     * @param id
     */
    void startOrStop(Integer status, Long id);

    /**
     * 根据id查询员工信息
     * @param id
     * @return
     */
    Employee getById(Long id);

    /**
     * 删除员工
     * @param id
     */
    void deleteById(Long id);

    /**
     * 修改员工信息
     * @param employeeDTO
     */
    void update(EmployeeDTO employeeDTO);
}

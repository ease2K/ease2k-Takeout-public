package com.ease2k.service;

import com.ease2k.dto.EmployeeDTO;
import com.ease2k.dto.EmployeeLoginDTO;
import com.ease2k.dto.EmployeePageQueryDTO;
import com.ease2k.dto.PasswordEditDTO;
import com.ease2k.entity.Employee;
import com.ease2k.result.PageResult;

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

    /**
     * 检查员工账号是否启用
     * @param id
     * @return
     */
    boolean isEnabled(Long id);

    /**
     * 新增员工
     * @param employeeDTO
     */
    public void save(EmployeeDTO employeeDTO);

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

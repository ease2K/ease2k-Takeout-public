package com.ease2k.mapper;

import com.github.pagehelper.Page;
import com.ease2k.annotation.AutoFill;
import com.ease2k.dto.EmployeePageQueryDTO;
import com.ease2k.entity.Employee;
import org.apache.ibatis.annotations.*;

@Mapper
public interface EmployeeMapper {

    /**
     * 根据用户名查询员工
     * @param username
     * @return
     */
    @Select("select * from employee where username = #{username}")
    Employee getByUsername(String username);

    @Update("update employee set password = #{passwordHash} "
            + "where id = #{id} and status = #{enabledStatus} "
            + "and cast(password as binary) = cast(#{previousPassword} as binary)")
    int updatePasswordIfUnchanged(@Param("id") Long id,
                                  @Param("previousPassword") String previousPassword,
                                  @Param("passwordHash") String passwordHash,
                                  @Param("enabledStatus") Integer enabledStatus);


    /**
     * 插入员工数据
     * @param employee
     */
    @Insert("insert into employee (username, name, password, phone, sex, id_number, status, permission_mask, create_time, update_time, create_user, update_user) " +
            "values (#{username}, #{name}, #{password}, #{phone}, #{sex}, #{idNumber}, #{status}, 0, #{createTime}, #{updateTime}, #{createUser}, #{updateUser})")
    @AutoFill(value = com.ease2k.enumeration.OperationType.INSERT)
    void insert(Employee employee);

    /**
     * 员工分页查询
     * @param employeePageQueryDTO
     * @return
     */
    Page<Employee> pageQuery(EmployeePageQueryDTO employeePageQueryDTO);

    /**
     * 修改员工信息
     * @param employee
     * @return
     */
    @AutoFill(value = com.ease2k.enumeration.OperationType.UPDATE)
    int update(Employee employee);

    /**
     * 根据id查询员工信息
     * @param id
     * @return
     */
    @Select("select * from employee where id = #{id}")
    Employee getById(Long id);

    /**
     * 删除员工
     * @param id
     * @return
     */
    @Delete("delete from employee where id = #{id}")
    int deleteById(@Param("id") Long id);

    /** 只读取鉴权需要的员工字段，避免加载密码和个人资料。 */
    @Select("select id, username, status, permission_mask from employee where id = #{id}")
    Employee getAccessById(@Param("id") Long id);

    /** 更新权限位掩码，并自动填充修改人和修改时间。 */
    @Update("update employee set permission_mask = #{permissionMask}, update_time = #{updateTime}, "
            + "update_user = #{updateUser} where id = #{id}")
    @AutoFill(value = com.ease2k.enumeration.OperationType.UPDATE)
    int updatePermissionMask(Employee employee);
}

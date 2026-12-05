package com.ease2k.service.impl;

import at.favre.lib.crypto.bcrypt.BCrypt;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import com.ease2k.constant.MessageConstant;
import com.ease2k.constant.PasswordConstant;
import com.ease2k.constant.StatusConstant;
import com.ease2k.context.BaseContext;
import com.ease2k.dto.EmployeeDTO;
import com.ease2k.dto.EmployeeLoginDTO;
import com.ease2k.dto.EmployeePageQueryDTO;
import com.ease2k.dto.PasswordEditDTO;
import com.ease2k.entity.Employee;
import com.ease2k.exception.AccountLockedException;
import com.ease2k.exception.AccountNotFoundException;
import com.ease2k.exception.BaseException;
import com.ease2k.exception.EmployeeDeletionForbiddenException;
import com.ease2k.exception.PasswordEditFailedException;
import com.ease2k.exception.PasswordErrorException;
import com.ease2k.mapper.EmployeeMapper;
import com.ease2k.result.PageResult;
import com.ease2k.service.EmployeeService;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.regex.Pattern;

@Service
public class EmployeeServiceImpl implements EmployeeService {

    private static final String ADMIN_USERNAME = "admin";
    private static final int BCRYPT_COST = 12;
    private static final int MIN_PASSWORD_LENGTH = 6;
    private static final int BCRYPT_MAX_PASSWORD_BYTES = 72;
    private static final Pattern BCRYPT_PREFIX = Pattern.compile("^\\$2[aby]\\$");
    private static final Pattern PASSWORD_DIGIT = Pattern.compile("[0-9]");
    private static final Pattern PASSWORD_UPPERCASE = Pattern.compile("[A-Z]");
    private static final Pattern PASSWORD_LOWERCASE = Pattern.compile("[a-z]");
    private static final Pattern PASSWORD_SPECIAL_CHARACTER = Pattern.compile("\\p{Punct}");

    @Autowired
    private EmployeeMapper employeeMapper;

    /**
     * 员工登录
     *
     * @param employeeLoginDTO
     * @return
     */
    @Override
    public Employee login(EmployeeLoginDTO employeeLoginDTO) {
        String username = employeeLoginDTO.getUsername();
        String password = employeeLoginDTO.getPassword();

        //1、根据用户名查询数据库中的数据
        Employee employee = employeeMapper.getByUsername(username);

        //2、处理各种异常情况（用户名不存在、密码不对、账号被锁定）
        if (employee == null) {
            //账号不存在
            throw new AccountNotFoundException(MessageConstant.ACCOUNT_NOT_FOUND);
        }

        String storedPassword = employee.getPassword();
        if (!matchesPassword(password, storedPassword)) {
            throw new PasswordErrorException(MessageConstant.PASSWORD_ERROR);
        }

        if (!StatusConstant.ENABLE.equals(employee.getStatus())) {
            //账号被锁定
            throw new AccountLockedException(MessageConstant.ACCOUNT_LOCKED);
        }

        //旧密码校验成功后，用随机盐生成 BCrypt 哈希并更新数据库
        if (!isBcryptPassword(storedPassword)) {
            String passwordHash = hashPassword(password.getBytes(StandardCharsets.UTF_8));
            if (employeeMapper.updatePasswordIfUnchanged(employee.getId(), storedPassword, passwordHash,
                    StatusConstant.ENABLE) == 0) {
                throw new PasswordErrorException(MessageConstant.PASSWORD_ERROR);
            }
            employee.setPassword(passwordHash);
        }

        //3、返回实体对象
        return employee;
    }

    /**
     * 修改密码
     *
     * @param request
     */
    @Override
    public void editPassword(PasswordEditDTO request) {
        Long employeeId = BaseContext.getCurrentId();
        if (employeeId == null || !employeeId.equals(request.getEmpId())) {
            throw new PasswordEditFailedException("只能修改自己的密码");
        }

        String newPassword = request.getNewPassword();
        if (!StringUtils.hasText(newPassword)
                || newPassword.codePointCount(0, newPassword.length()) < MIN_PASSWORD_LENGTH) {
            throw new PasswordEditFailedException("新密码至少需要 " + MIN_PASSWORD_LENGTH + " 个字符");
        }
        byte[] newPasswordBytes = newPassword.getBytes(StandardCharsets.UTF_8);
        if (newPasswordBytes.length > BCRYPT_MAX_PASSWORD_BYTES) {
            throw new PasswordEditFailedException("新密码不能超过 " + BCRYPT_MAX_PASSWORD_BYTES + " 个 UTF-8 字节");
        }
        if (!PASSWORD_DIGIT.matcher(newPassword).find()
                || !PASSWORD_UPPERCASE.matcher(newPassword).find()
                || !PASSWORD_LOWERCASE.matcher(newPassword).find()
                || !PASSWORD_SPECIAL_CHARACTER.matcher(newPassword).find()) {
            throw new PasswordEditFailedException("新密码必须包含数字、大写英文字母、小写英文字母和英文标点或符号（如 !、@、#、_）");
        }

        Employee employee = getRequiredEmployee(employeeId);
        if (!StatusConstant.ENABLE.equals(employee.getStatus())) {
            throw new AccountLockedException(MessageConstant.ACCOUNT_LOCKED);
        }
        String storedPassword = employee.getPassword();
        if (!matchesPassword(request.getOldPassword(), storedPassword)) {
            throw new PasswordEditFailedException("当前密码错误");
        }

        String passwordHash = hashPassword(newPasswordBytes);
        if (employeeMapper.updatePasswordIfUnchanged(employeeId, storedPassword, passwordHash,
                StatusConstant.ENABLE) == 0) {
            throw new PasswordEditFailedException("账号状态或密码已变更，请重新登录后再试");
        }
    }

    @Override
    public boolean isEnabled(Long id) {
        return StatusConstant.ENABLE.equals(employeeMapper.getStatusById(id));
    }

    /**
     * 新增员工
     * @param employeeDTO
     */
    @Override
    public void save(EmployeeDTO employeeDTO){
        requireUnreservedUsername(employeeDTO.getUsername());
        Employee employee = new Employee();

        //对象属性拷贝
        BeanUtils.copyProperties(employeeDTO, employee);

        //设置账号状态，默认正常
        employee.setStatus(StatusConstant.ENABLE);

        //设置默认密码123456，使用BCrypt加密
        employee.setPassword(BCrypt.with(BCrypt.Version.VERSION_2B).hashToString(BCRYPT_COST, PasswordConstant.DEFAULT_PASSWORD.toCharArray()));
//        String defaultPassword = "123456";

        //设置创建和修改时间
        //employee.setCreateTime(LocalDateTime.now());
        //employee.setUpdateTime(LocalDateTime.now());

        //设置创建和修改人
        //employee.setCreateUser(BaseContext.getCurrentId());
        //employee.setUpdateUser(BaseContext.getCurrentId());

        //插入数据到数据库
        employeeMapper.insert(employee);
    }

    /**
     * 员工分页查询
     * @param employeePageQueryDTO
     * @return
     */
    @Override
    public PageResult pageQuery(EmployeePageQueryDTO employeePageQueryDTO) {
        PageHelper.startPage(employeePageQueryDTO.getPage(), employeePageQueryDTO.getPageSize());
        Page<Employee> page = employeeMapper.pageQuery(employeePageQueryDTO);
        return new PageResult(page.getTotal(), page.getResult());
    }

    /**
     * 启用或禁用员工账号
     * @param status
     * @param id
     */
    @Override
    public void startOrStop(Integer status, Long id) {
        if (!StatusConstant.ENABLE.equals(status) && !StatusConstant.DISABLE.equals(status)) {
            throw new BaseException("员工状态只能为 0 或 1");
        }
        requireEditableEmployee(id);

        Employee employee = Employee.builder()
                .id(id)
                .status(status)
                .build();
        if (employeeMapper.update(employee) == 0) {
            throw new AccountNotFoundException(MessageConstant.ACCOUNT_NOT_FOUND);
        }
    }

    /**
     * 根据id查询员工信息
     * @param id
     * @return
     */
    @Override
    public Employee getById(Long id) {
        Employee employee = getRequiredEmployee(id);
        employee.setPassword("****");
        return employee;
    }

    /**
     * 删除员工
     * @param id
     */
    @Override
    public void deleteById(Long id) {
        // 使用已验证的登录账号判断权限，删除请求只接收目标员工 ID。
        Long currentId = BaseContext.getCurrentId();
        Employee operator = currentId == null ? null : employeeMapper.getById(currentId);
        if (operator == null || !StatusConstant.ENABLE.equals(operator.getStatus())
                || !ADMIN_USERNAME.equalsIgnoreCase(operator.getUsername())) {
            throw new EmployeeDeletionForbiddenException("只有内置管理员可以删除员工");
        }

        Employee employee = getRequiredEmployee(id);
        if (ADMIN_USERNAME.equalsIgnoreCase(employee.getUsername())) {
            throw new BaseException("内置管理员账号不能删除");
        }
        if (employeeMapper.deleteById(id) == 0) {
            throw new AccountNotFoundException(MessageConstant.ACCOUNT_NOT_FOUND);
        }
    }

    /**
     * 修改员工信息
     * @param employeeDTO
     */
    @Override
    public void update(EmployeeDTO employeeDTO) {
        requireEditableEmployee(employeeDTO.getId());
        requireUnreservedUsername(employeeDTO.getUsername());

        Employee employee = new Employee();
        BeanUtils.copyProperties(employeeDTO, employee);
        //employee.setUpdateTime(LocalDateTime.now());
        //employee.setUpdateUser(BaseContext.getCurrentId());

        if (employeeMapper.update(employee) == 0) {
            throw new AccountNotFoundException(MessageConstant.ACCOUNT_NOT_FOUND);
        }
    }

    /**
     * 密码是否匹配
     * @param password
     * @param storedPassword
     * @return
     */
    private boolean matchesPassword(String password, String storedPassword) {
        if (password == null) {
            return false;
        }
        byte[] passwordBytes = password.getBytes(StandardCharsets.UTF_8);
        if (passwordBytes.length > BCRYPT_MAX_PASSWORD_BYTES) {
            return false;
        }

        // 兼容旧账号首次登录或修改密码。
        if (isBcryptPassword(storedPassword)) {
            return BCrypt.verifyer().verify(passwordBytes, storedPassword.getBytes(StandardCharsets.US_ASCII)).verified;
        }
        return password.equals(storedPassword);
    }

    private boolean isBcryptPassword(String storedPassword) {
        return storedPassword != null && BCRYPT_PREFIX.matcher(storedPassword).find();
    }

    /**
     * 加密
     * @param passwordBytes
     * @return
     */
    private String hashPassword(byte[] passwordBytes) {
        byte[] hash = BCrypt.with(BCrypt.Version.VERSION_2B).hash(BCRYPT_COST, passwordBytes);
        return new String(hash, StandardCharsets.US_ASCII);
    }

    private void requireEditableEmployee(Long id) {
        Employee employee = getRequiredEmployee(id);
        if (ADMIN_USERNAME.equalsIgnoreCase(employee.getUsername())) {
            throw new BaseException("内置管理员账号不能修改或禁用");
        }
    }

    private void requireUnreservedUsername(String username) {
        if (username != null && ADMIN_USERNAME.equalsIgnoreCase(username.strip())) {
            throw new BaseException("admin 是内置管理员保留账号");
        }
    }

    private Employee getRequiredEmployee(Long id) {
        Employee employee = id == null ? null : employeeMapper.getById(id);
        if (employee == null) {
            throw new AccountNotFoundException(MessageConstant.ACCOUNT_NOT_FOUND);
        }
        return employee;
    }
}

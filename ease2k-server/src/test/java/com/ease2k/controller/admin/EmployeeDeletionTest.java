package com.ease2k.controller.admin;

import at.favre.lib.crypto.bcrypt.BCrypt;
import com.ease2k.authorization.AdminPermission;
import com.ease2k.constant.JwtClaimsConstant;
import com.ease2k.constant.MessageConstant;
import com.ease2k.constant.StatusConstant;
import com.ease2k.entity.Employee;
import com.ease2k.handler.GlobalExceptionHandler;
import com.ease2k.interceptor.JwtTokenAdminInterceptor;
import com.ease2k.mapper.EmployeeMapper;
import com.ease2k.properties.JwtProperties;
import com.ease2k.service.impl.EmployeeServiceImpl;
import com.ease2k.utils.JwtUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.json.JsonMapper;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class EmployeeDeletionTest {

    private static final String EMPLOYEE_PATH = "/admin/employee";
    private static final long ADMIN_ID = 1L;
    private static final long EMPLOYEE_ID = 2L;
    private static final long OTHER_EMPLOYEE_ID = 3L;

    @Mock
    private EmployeeMapper employeeMapper;

    private final JwtProperties jwtProperties = new JwtProperties();
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        jwtProperties.setAdminTokenName("token");
        jwtProperties.setAdminSecretKey("employee-deletion-test-key");
        jwtProperties.setAdminTtl(60_000);

        EmployeeServiceImpl service = new EmployeeServiceImpl();
        ReflectionTestUtils.setField(service, "employeeMapper", employeeMapper);
        EmployeeController controller = new EmployeeController();
        ReflectionTestUtils.setField(controller, "employeeService", service);
        JwtTokenAdminInterceptor interceptor = new JwtTokenAdminInterceptor();
        ReflectionTestUtils.setField(interceptor, "employeeService", service);
        ReflectionTestUtils.setField(interceptor, "jwtProperties", jwtProperties);

        mvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .addInterceptors(interceptor)
                .build();
    }

    @Test
    void administratorCanPermanentlyDeleteAnEmployee() throws Exception {
        stubAdministratorForDeletion();
        when(employeeMapper.getById(EMPLOYEE_ID)).thenReturn(Employee.builder().username("staff").build());
        when(employeeMapper.deleteById(EMPLOYEE_ID)).thenReturn(1);

        mvc.perform(delete(EMPLOYEE_PATH + "/{id}", EMPLOYEE_ID).header("token", token(ADMIN_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(1));

        verify(employeeMapper).deleteById(EMPLOYEE_ID);
    }

    @Test
    void ordinaryEmployeeCannotCallDeleteDirectly() throws Exception {
        stubEmployee(31);

        mvc.perform(delete(EMPLOYEE_PATH + "/{id}", OTHER_EMPLOYEE_ID).header("token", token(EMPLOYEE_ID)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.msg").value("此操作仅向内置管理员开放"));

        verify(employeeMapper, never()).getById(OTHER_EMPLOYEE_ID);
        verify(employeeMapper, never()).deleteById(any());
    }

    @Test
    void rejectsUnauthenticatedDeletion() throws Exception {
        mvc.perform(delete(EMPLOYEE_PATH + "/{id}", EMPLOYEE_ID))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(employeeMapper);
    }

    @Test
    void administratorCannotDeleteTheBuiltInAccount() throws Exception {
        stubAdministratorForDeletion();

        mvc.perform(delete(EMPLOYEE_PATH + "/{id}", ADMIN_ID).header("token", token(ADMIN_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.msg").value("内置管理员账号不能删除"));

        verify(employeeMapper, never()).deleteById(any());
    }

    @Test
    void administratorGetsAnErrorWhenTheEmployeeDoesNotExist() throws Exception {
        stubAdministratorForDeletion();

        mvc.perform(delete(EMPLOYEE_PATH + "/{id}", EMPLOYEE_ID).header("token", token(ADMIN_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.msg").value(MessageConstant.ACCOUNT_NOT_FOUND));

        verify(employeeMapper, never()).deleteById(any());
    }

    @Test
    void reservedAdministratorUsernameCannotBeCreatedOrAssigned() throws Exception {
        stubAdministrator();
        when(employeeMapper.getById(EMPLOYEE_ID)).thenReturn(Employee.builder().username("staff").build());
        String adminToken = token(ADMIN_ID);

        mvc.perform(post(EMPLOYEE_PATH).header("token", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"ADMIN\"}"))
                .andExpect(jsonPath("$.code").value(0));
        mvc.perform(put(EMPLOYEE_PATH).header("token", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"id\":2,\"username\":\" Admin \"}"))
                .andExpect(jsonPath("$.code").value(0));

        verify(employeeMapper, never()).insert(any());
        verify(employeeMapper, never()).update(any());
    }

    @Test
    void administratorReceivesADifferentInitialPasswordOnceForEachNewEmployee() throws Exception {
        stubAdministrator();
        String adminToken = token(ADMIN_ID);
        String firstPassword = createEmployee(adminToken, "new_employee");
        String secondPassword = createEmployee(adminToken, "other_employee");

        ArgumentCaptor<Employee> inserted = ArgumentCaptor.forClass(Employee.class);
        verify(employeeMapper, times(2)).insert(inserted.capture());
        List<Employee> employees = inserted.getAllValues();
        assertInitialPassword(firstPassword, employees.get(0).getPassword());
        assertInitialPassword(secondPassword, employees.get(1).getPassword());
        assertNotEquals(firstPassword, secondPassword);

        when(employeeMapper.getById(EMPLOYEE_ID)).thenReturn(employees.get(0));
        mvc.perform(get(EMPLOYEE_PATH + "/{id}", EMPLOYEE_ID).header("token", adminToken))
                .andExpect(jsonPath("$.data.password").value("****"))
                .andExpect(jsonPath("$.data.initialPassword").doesNotExist());
    }

    @Test
    void ordinaryEmployeeCannotCreateAccountsOrReceiveInitialPasswords() throws Exception {
        stubEmployee(31);
        mvc.perform(post(EMPLOYEE_PATH).header("token", token(EMPLOYEE_ID))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"new_employee\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.data.initialPassword").doesNotExist());
        verify(employeeMapper, never()).insert(any());
    }

    private String createEmployee(String adminToken, String username) throws Exception {
        JsonMapper mapper = JsonMapper.builder().build();
        String body = mapper.writeValueAsString(Map.of("username", username));
        String response = mvc.perform(post(EMPLOYEE_PATH).header("token", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.code").value(1))
                .andExpect(jsonPath("$.data.initialPassword").isString())
                .andReturn().getResponse().getContentAsString();
        return mapper.readTree(response).path("data").path("initialPassword").asText();
    }

    private void assertInitialPassword(String password, String storedHash) {
        assertEquals(20, password.length());
        assertTrue(password.matches("(?=.*[a-z])(?=.*[A-Z])(?=.*[0-9])(?=.*\\p{Punct}).{20}"));
        assertTrue(storedHash.startsWith("$2b$"));
        assertTrue(BCrypt.verifyer().verify(password.toCharArray(), storedHash).verified);
    }

    @Test
    void administratorCanReadGrantAndClearAnEmployeesPermissions() throws Exception {
        stubAdministrator();
        Employee employee = stubEmployee(AdminPermission.maskOf(List.of("ORDERS")));
        when(employeeMapper.getById(EMPLOYEE_ID)).thenReturn(employee);
        when(employeeMapper.updatePermissionMask(any())).thenAnswer(invocation -> {
            Employee update = invocation.getArgument(0);
            employee.setPermissionMask(update.getPermissionMask());
            return 1;
        });

        mvc.perform(get(EMPLOYEE_PATH + "/{id}/permissions", EMPLOYEE_ID).header("token", token(ADMIN_ID)))
                .andExpect(jsonPath("$.data[0]").value("ORDERS"));
        mvc.perform(put(EMPLOYEE_PATH + "/{id}/permissions", EMPLOYEE_ID).header("token", token(ADMIN_ID))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"permissions\":[\"REPORTS\"]}"))
                .andExpect(jsonPath("$.code").value(1));
        mvc.perform(get(EMPLOYEE_PATH + "/me").header("token", token(EMPLOYEE_ID)))
                .andExpect(jsonPath("$.data.permissions[0]").value("REPORTS"))
                .andExpect(jsonPath("$.data.permissions.length()").value(1));
        mvc.perform(put(EMPLOYEE_PATH + "/{id}/permissions", EMPLOYEE_ID).header("token", token(ADMIN_ID))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"permissions\":[]}"))
                .andExpect(jsonPath("$.code").value(1));
        mvc.perform(get(EMPLOYEE_PATH + "/me").header("token", token(EMPLOYEE_ID)))
                .andExpect(jsonPath("$.data.admin").value(false))
                .andExpect(jsonPath("$.data.permissions").isEmpty());

        verify(employeeMapper).updatePermissionMask(argThat(update ->
                update.getId().equals(EMPLOYEE_ID) && update.getPermissionMask() == 0));
    }

    @Test
    void employeeWithAllBusinessPermissionsCannotManageEmployeesOrGrantPermissions() throws Exception {
        stubEmployee(31);
        String employeeToken = token(EMPLOYEE_ID);

        mvc.perform(get(EMPLOYEE_PATH + "/page").header("token", employeeToken))
                .andExpect(status().isForbidden());
        mvc.perform(get(EMPLOYEE_PATH + "/{id}/permissions", EMPLOYEE_ID).header("token", employeeToken))
                .andExpect(status().isForbidden());
        mvc.perform(put(EMPLOYEE_PATH + "/{id}/permissions", EMPLOYEE_ID).header("token", employeeToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"permissions\":[\"ORDERS\"]}"))
                .andExpect(status().isForbidden());
        mvc.perform(post(EMPLOYEE_PATH + "/logout").header("token", employeeToken))
                .andExpect(jsonPath("$.code").value(1));

        verify(employeeMapper, never()).updatePermissionMask(any());
    }

    @Test
    void administratorCannotAssignAdminPrivilegeOrChangeTheBuiltInAccountsPermissions() throws Exception {
        Employee admin = stubAdministrator();
        when(employeeMapper.getById(ADMIN_ID)).thenReturn(admin);
        when(employeeMapper.getById(EMPLOYEE_ID)).thenReturn(Employee.builder().username("staff").build());
        String adminToken = token(ADMIN_ID);

        mvc.perform(get(EMPLOYEE_PATH + "/me").header("token", adminToken))
                .andExpect(jsonPath("$.data.admin").value(true))
                .andExpect(jsonPath("$.data.permissions.length()").value(5));
        mvc.perform(put(EMPLOYEE_PATH + "/{id}/permissions", EMPLOYEE_ID).header("token", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"permissions\":[\"ADMIN\"]}"))
                .andExpect(jsonPath("$.code").value(0));
        mvc.perform(put(EMPLOYEE_PATH + "/{id}/permissions", ADMIN_ID).header("token", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"permissions\":[]}"))
                .andExpect(jsonPath("$.code").value(0));

        verify(employeeMapper, never()).updatePermissionMask(any());
    }

    private Employee stubAdministrator() {
        Employee admin = Employee.builder().username("admin").status(StatusConstant.ENABLE).build();
        when(employeeMapper.getAccessById(ADMIN_ID)).thenReturn(admin);
        return admin;
    }

    private void stubAdministratorForDeletion() {
        Employee admin = stubAdministrator();
        when(employeeMapper.getById(ADMIN_ID)).thenReturn(admin);
    }

    private Employee stubEmployee(int permissionMask) {
        Employee employee = Employee.builder().id(EMPLOYEE_ID).username("staff")
                .status(StatusConstant.ENABLE).permissionMask(permissionMask).build();
        when(employeeMapper.getAccessById(EMPLOYEE_ID)).thenReturn(employee);
        return employee;
    }

    private String token(long employeeId) {
        Map<String, Object> claims = new HashMap<>();
        claims.put(JwtClaimsConstant.EMP_ID, employeeId);
        return JwtUtil.createJWT(jwtProperties.getAdminSecretKey(), jwtProperties.getAdminTtl(), claims);
    }
}

package com.ease2k.controller.admin;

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
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.HashMap;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
        stubAdministrator();
        when(employeeMapper.getById(EMPLOYEE_ID)).thenReturn(Employee.builder().username("staff").build());
        when(employeeMapper.deleteById(EMPLOYEE_ID)).thenReturn(1);

        mvc.perform(delete(EMPLOYEE_PATH + "/{id}", EMPLOYEE_ID).header("token", token(ADMIN_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(1));

        verify(employeeMapper).deleteById(EMPLOYEE_ID);
    }

    @Test
    void ordinaryEmployeeCannotCallDeleteDirectly() throws Exception {
        when(employeeMapper.getStatusById(EMPLOYEE_ID)).thenReturn(StatusConstant.ENABLE);
        when(employeeMapper.getById(EMPLOYEE_ID)).thenReturn(Employee.builder()
                .username("staff").status(StatusConstant.ENABLE).build());

        mvc.perform(delete(EMPLOYEE_PATH + "/{id}", OTHER_EMPLOYEE_ID).header("token", token(EMPLOYEE_ID)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.msg").value("只有内置管理员可以删除员工"));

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
        stubAdministrator();

        mvc.perform(delete(EMPLOYEE_PATH + "/{id}", ADMIN_ID).header("token", token(ADMIN_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.msg").value("内置管理员账号不能删除"));

        verify(employeeMapper, never()).deleteById(any());
    }

    @Test
    void administratorGetsAnErrorWhenTheEmployeeDoesNotExist() throws Exception {
        stubAdministrator();

        mvc.perform(delete(EMPLOYEE_PATH + "/{id}", EMPLOYEE_ID).header("token", token(ADMIN_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.msg").value(MessageConstant.ACCOUNT_NOT_FOUND));

        verify(employeeMapper, never()).deleteById(any());
    }

    @Test
    void reservedAdministratorUsernameCannotBeCreatedOrAssigned() throws Exception {
        when(employeeMapper.getStatusById(EMPLOYEE_ID)).thenReturn(StatusConstant.ENABLE);
        when(employeeMapper.getById(EMPLOYEE_ID)).thenReturn(Employee.builder().username("staff").build());
        String employeeToken = token(EMPLOYEE_ID);

        mvc.perform(post(EMPLOYEE_PATH).header("token", employeeToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"ADMIN\"}"))
                .andExpect(jsonPath("$.code").value(0));
        mvc.perform(put(EMPLOYEE_PATH).header("token", employeeToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"id\":2,\"username\":\" Admin \"}"))
                .andExpect(jsonPath("$.code").value(0));

        verify(employeeMapper, never()).insert(any());
        verify(employeeMapper, never()).update(any());
    }

    private void stubAdministrator() {
        when(employeeMapper.getStatusById(ADMIN_ID)).thenReturn(StatusConstant.ENABLE);
        when(employeeMapper.getById(ADMIN_ID)).thenReturn(Employee.builder()
                .username("admin").status(StatusConstant.ENABLE).build());
    }

    private String token(long employeeId) {
        Map<String, Object> claims = new HashMap<>();
        claims.put(JwtClaimsConstant.EMP_ID, employeeId);
        return JwtUtil.createJWT(jwtProperties.getAdminSecretKey(), jwtProperties.getAdminTtl(), claims);
    }
}

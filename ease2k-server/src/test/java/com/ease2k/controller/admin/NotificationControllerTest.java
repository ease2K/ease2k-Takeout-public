package com.ease2k.controller.admin;

import com.ease2k.authorization.AdminPermission;
import com.ease2k.constant.JwtClaimsConstant;
import com.ease2k.entity.Employee;
import com.ease2k.entity.Notification;
import com.ease2k.handler.GlobalExceptionHandler;
import com.ease2k.interceptor.JwtTokenAdminInterceptor;
import com.ease2k.mapper.NotificationMapper;
import com.ease2k.properties.JwtProperties;
import com.ease2k.service.EmployeeService;
import com.ease2k.service.impl.NotificationServiceImpl;
import com.ease2k.utils.JwtUtil;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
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
import java.util.List;
import java.util.Map;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class NotificationControllerTest {

    private static final long EMPLOYEE_ID = 7L;
    private static final long OTHER_EMPLOYEE_ID = 8L;
    private static final String BASE_PATH = "/admin/messages";
    private static final String TOKEN_HEADER = "token";
    private static final String TOKEN_KEY = "notification-controller-test-key";

    @Mock private NotificationMapper notificationMapper;
    @Mock private EmployeeService employeeService;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        JwtProperties jwtProperties = new JwtProperties();
        jwtProperties.setAdminTokenName(TOKEN_HEADER);
        jwtProperties.setAdminSecretKey(TOKEN_KEY);
        JwtTokenAdminInterceptor interceptor = new JwtTokenAdminInterceptor();
        ReflectionTestUtils.setField(interceptor, "employeeService", employeeService);
        ReflectionTestUtils.setField(interceptor, "jwtProperties", jwtProperties);

        mvc = MockMvcBuilders.standaloneSetup(new NotificationController(new NotificationServiceImpl(notificationMapper)))
                .setControllerAdvice(new GlobalExceptionHandler())
                .addInterceptors(interceptor)
                .build();
    }

    @Test
    void rejectsRequestsWithoutAnEmployeeToken() throws Exception {
        mvc.perform(get(BASE_PATH + "/page")).andExpect(status().isUnauthorized());
        mvc.perform(put(BASE_PATH + "/{id}", 10L)).andExpect(status().isUnauthorized());
        verifyNoInteractions(notificationMapper);
    }

    @Test
    void usesTokenEmployeeForSingleAndBatchReadsAndUnreadCounts() throws Exception {
        String firstToken = token(EMPLOYEE_ID);
        String otherToken = token(OTHER_EMPLOYEE_ID);
        when(notificationMapper.countUnread(EMPLOYEE_ID)).thenReturn(1L);
        when(notificationMapper.countUnread(OTHER_EMPLOYEE_ID)).thenReturn(3L);

        mvc.perform(put(BASE_PATH + "/{id}", 10L).header(TOKEN_HEADER, firstToken))
                .andExpect(jsonPath("$.code").value(1));
        mvc.perform(put(BASE_PATH + "/batch").header(TOKEN_HEADER, firstToken)
                        .param("employeeId", Long.toString(OTHER_EMPLOYEE_ID))
                        .contentType(MediaType.APPLICATION_JSON).content("[11, 12]"))
                .andExpect(jsonPath("$.code").value(1));
        mvc.perform(get(BASE_PATH + "/countUnread").header(TOKEN_HEADER, firstToken))
                .andExpect(jsonPath("$.data").value(1));
        mvc.perform(get(BASE_PATH + "/countUnread").header(TOKEN_HEADER, otherToken))
                .andExpect(jsonPath("$.data").value(3));

        verify(notificationMapper).markRead(EMPLOYEE_ID, List.of(10L));
        verify(notificationMapper).markRead(EMPLOYEE_ID, List.of(11L, 12L));
    }

    @Test
    void returnsPagedReadNotificationsInTheFrontendFormat() throws Exception {
        when(notificationMapper.page(EMPLOYEE_ID, true)).thenAnswer(invocation -> {
            Notification notification = new Notification();
            notification.setId(10L);
            notification.setType(Notification.ORDER_REMINDER);
            notification.setOrderId(20L);
            Page<Notification> page = PageHelper.getLocalPage();
            page.setTotal(15);
            page.add(notification);
            return page;
        });

        mvc.perform(get(BASE_PATH + "/page").header(TOKEN_HEADER, token(EMPLOYEE_ID))
                        .param("pageNum", "2").param("pageSize", "10").param("status", "2"))
                .andExpect(jsonPath("$.data.total").value(15))
                .andExpect(jsonPath("$.data.records[0].id").value(10))
                .andExpect(jsonPath("$.data.records[0].type").value(4))
                .andExpect(jsonPath("$.data.records[0].orderId").value(20));
    }

    @Test
    void rejectsInvalidStatusAndBatchIdsBeforeAccessingTheDatabase() throws Exception {
        String token = token(EMPLOYEE_ID);
        mvc.perform(get(BASE_PATH + "/page").header(TOKEN_HEADER, token).param("status", "3"))
                .andExpect(jsonPath("$.code").value(0));
        mvc.perform(put(BASE_PATH + "/batch").header(TOKEN_HEADER, token)
                        .contentType(MediaType.APPLICATION_JSON).content("[0, null]"))
                .andExpect(jsonPath("$.code").value(0));
        verifyNoInteractions(notificationMapper);
    }

    @Test
    void revocationAppliesToTheNextRequestUsingTheSameToken() throws Exception {
        String token = token(EMPLOYEE_ID);
        when(notificationMapper.countUnread(EMPLOYEE_ID)).thenReturn(1L);

        mvc.perform(get(BASE_PATH + "/countUnread").header(TOKEN_HEADER, token))
                .andExpect(jsonPath("$.data").value(1));
        when(employeeService.getEnabledAccess(EMPLOYEE_ID)).thenReturn(Employee.builder().permissionMask(0).build());
        mvc.perform(get(BASE_PATH + "/countUnread").header(TOKEN_HEADER, token))
                .andExpect(status().isForbidden());
    }

    private String token(long employeeId) {
        when(employeeService.getEnabledAccess(employeeId)).thenReturn(Employee.builder()
                .permissionMask(AdminPermission.maskOf(List.of("ORDERS"))).build());
        Map<String, Object> claims = new HashMap<>();
        claims.put(JwtClaimsConstant.EMP_ID, employeeId);
        return JwtUtil.createJWT(TOKEN_KEY, 60_000, claims);
    }
}

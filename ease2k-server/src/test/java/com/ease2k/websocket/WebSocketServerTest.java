package com.ease2k.websocket;

import com.ease2k.authorization.AdminPermission;
import com.ease2k.constant.JwtClaimsConstant;
import com.ease2k.entity.Employee;
import com.ease2k.properties.JwtProperties;
import com.ease2k.service.EmployeeService;
import com.ease2k.utils.JwtUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.event.TransactionalEventListenerFactory;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import tools.jackson.databind.json.JsonMapper;

import javax.sql.DataSource;
import java.sql.Connection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class WebSocketServerTest {

    private static final String ADMIN_SECRET = "admin-test-secret-for-hmac-signing-1234";
    private final EmployeeService employees = mock(EmployeeService.class);
    private final JsonMapper jsonMapper = JsonMapper.builder().build();
    private WebSocketServer webSocketServer;

    @BeforeEach
    void setUp() {
        JwtProperties properties = new JwtProperties();
        properties.setAdminSecretKey(ADMIN_SECRET);
        webSocketServer = new WebSocketServer(properties, employees, jsonMapper, Runnable::run);
    }

    @Test
    void sendsOnlyCommittedNoticesToAuthenticatedEmployees() throws Exception {
        WebSocketSession employee = connect("employee");
        WebSocketSession anonymous = connect("anonymous");
        when(employees.getEnabledAccess(7L)).thenReturn(orderEmployee());
        webSocketServer.handleTextMessage(employee, new TextMessage(employeeToken(7L)));
        clearInvocations(employee);

        DataSource dataSource = mock(DataSource.class);
        when(dataSource.getConnection()).thenReturn(mock(Connection.class));
        TransactionTemplate transaction = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
        OrderNotice notice = new OrderNotice(1, "9007199254740993", "新订单");
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.registerBean(TransactionalEventListenerFactory.class);
            context.registerBean(WebSocketServer.class, () -> webSocketServer);
            context.refresh();

            transaction.executeWithoutResult(status -> {
                context.publishEvent(new OrderNotice(2, "8", "回滚的催单"));
                status.setRollbackOnly();
            });
            transaction.executeWithoutResult(status -> {
                context.publishEvent(notice);
                verifyNoInteractions(employee);
            });
        }

        ArgumentCaptor<TextMessage> message = ArgumentCaptor.forClass(TextMessage.class);
        verify(employee).sendMessage(message.capture());
        assertEquals(notice, jsonMapper.readValue(message.getValue().getPayload(), OrderNotice.class));
        verify(anonymous, never()).sendMessage(any());
    }

    @Test
    void closesInvalidTokensAndStopsSendingWhenAnEmployeeIsDisabled() throws Exception {
        WebSocketSession invalid = connect("invalid");
        WebSocketSession employee = connect("disabled");
        when(employees.getEnabledAccess(7L)).thenReturn(orderEmployee(), (Employee) null);

        webSocketServer.handleTextMessage(invalid, new TextMessage("invalid-token"));
        webSocketServer.handleTextMessage(employee, new TextMessage(employeeToken(7L)));
        webSocketServer.afterOrderCommit(new OrderNotice(2, "10", "顾客催单"));

        verify(invalid).close(CloseStatus.POLICY_VIOLATION);
        verify(employee).close(CloseStatus.POLICY_VIOLATION);
        verify(invalid, never()).sendMessage(any());
        verify(employee, never()).sendMessage(any());
    }

    @Test
    void requiresOrderPermissionAtConnectionAndBeforeSendingAnOrderNotice() throws Exception {
        WebSocketSession blocked = connect("blocked");
        WebSocketSession revoked = connect("revoked");
        Employee noOrders = Employee.builder().permissionMask(AdminPermission.maskOf(List.of("CATALOG"))).build();
        when(employees.getEnabledAccess(7L)).thenReturn(noOrders);
        when(employees.getEnabledAccess(8L)).thenReturn(orderEmployee(), noOrders);

        webSocketServer.handleTextMessage(blocked, new TextMessage(employeeToken(7L)));
        webSocketServer.handleTextMessage(revoked, new TextMessage(employeeToken(8L)));
        webSocketServer.afterOrderCommit(new OrderNotice(1, "10", "新订单"));

        verify(blocked).close(CloseStatus.POLICY_VIOLATION);
        verify(revoked).close(CloseStatus.POLICY_VIOLATION);
        verify(blocked, never()).sendMessage(any());
        verify(revoked, never()).sendMessage(any());
    }

    /** 权限查询发生暂时性异常时，等 MQ 重试再统一发送。 */
    @Test
    void brokerChecksAllRecipientsBeforeSending() throws Exception {
        WebSocketSession first = connect("first");
        WebSocketSession second = connect("second");
        when(employees.getEnabledAccess(7L)).thenReturn(orderEmployee());
        when(employees.getEnabledAccess(8L)).thenReturn(orderEmployee())
                .thenThrow(new IllegalStateException()).thenReturn(orderEmployee());
        webSocketServer.handleTextMessage(first, new TextMessage(employeeToken(7L)));
        webSocketServer.handleTextMessage(second, new TextMessage(employeeToken(8L)));
        var notice = new OrderNotice(2, "10", "顾客催单");
        assertThrows(IllegalStateException.class, () -> webSocketServer.broadcast(notice));
        verify(first, never()).sendMessage(any());
        verify(second, never()).sendMessage(any());
        webSocketServer.broadcast(notice);
        verify(first).sendMessage(any(TextMessage.class));
        verify(second).sendMessage(any(TextMessage.class));
    }

    private Employee orderEmployee() {
        return Employee.builder().permissionMask(AdminPermission.maskOf(List.of("ORDERS"))).build();
    }

    private WebSocketSession connect(String id) {
        WebSocketSession session = mock(WebSocketSession.class);
        when(session.getId()).thenReturn(id);
        when(session.isOpen()).thenReturn(true);
        webSocketServer.afterConnectionEstablished(session);
        return session;
    }

    private String employeeToken(Long id) {
        return JwtUtil.createJWT(ADMIN_SECRET, 60_000, new HashMap<>(Map.of(JwtClaimsConstant.EMP_ID, id)));
    }
}

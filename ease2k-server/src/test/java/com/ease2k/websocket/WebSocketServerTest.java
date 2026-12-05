package com.ease2k.websocket;

import com.ease2k.constant.JwtClaimsConstant;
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
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
        when(employees.isEnabled(7L)).thenReturn(true);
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
        when(employees.isEnabled(7L)).thenReturn(true, false);

        webSocketServer.handleTextMessage(invalid, new TextMessage("invalid-token"));
        webSocketServer.handleTextMessage(employee, new TextMessage(employeeToken(7L)));
        webSocketServer.afterOrderCommit(new OrderNotice(2, "10", "顾客催单"));

        verify(invalid).close(CloseStatus.POLICY_VIOLATION);
        verify(employee).close(CloseStatus.POLICY_VIOLATION);
        verify(invalid, never()).sendMessage(any());
        verify(employee, never()).sendMessage(any());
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

package com.ease2k.websocket;

import com.ease2k.authorization.AdminPermission;
import com.ease2k.constant.JwtClaimsConstant;
import com.ease2k.properties.JwtProperties;
import com.ease2k.service.EmployeeService;
import com.ease2k.utils.JwtUtil;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.PingMessage;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

/**
 * 给已通过员工认证的管理端连接推送订单通知。
 */
@Slf4j
@Component
public class WebSocketServer extends TextWebSocketHandler {

    private final Map<String, Connection> connections = new ConcurrentHashMap<>();
    private final JwtProperties jwtProperties;
    private final EmployeeService employeeService;
    private final JsonMapper jsonMapper;
    private final Executor executor;

    public WebSocketServer(JwtProperties jwtProperties, EmployeeService employeeService,
                           JsonMapper jsonMapper, @Qualifier("orderNotificationExecutor") Executor executor) {
        this.jwtProperties = jwtProperties;
        this.employeeService = employeeService;
        this.jsonMapper = jsonMapper;
        this.executor = executor;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        session.setTextMessageSizeLimit(2048);
        connections.put(session.getId(), new Connection(session));
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        Connection connection = connections.get(session.getId());
        if (connection == null || connection.employee != null) {
            return;
        }

        // 浏览器连接成功后用第一条消息提交员工令牌。
        EmployeeSession employee;
        try {
            Claims claims = JwtUtil.parseJWT(jwtProperties.getAdminSecretKey(), message.getPayload());
            Long employeeId = Long.valueOf(String.valueOf(claims.get(JwtClaimsConstant.EMP_ID)));
            if (claims.getExpiration() == null || !Instant.now().isBefore(connection.authenticationDeadline)
                    || !canReceiveOrders(employeeId)) {
                closeConnection(connection, CloseStatus.POLICY_VIOLATION);
                return;
            }
            employee = new EmployeeSession(employeeId, claims.getExpiration().toInstant());
        } catch (JwtException | IllegalArgumentException ex) {
            closeConnection(connection, CloseStatus.POLICY_VIOLATION);
            return;
        }

        connection.employee = employee;
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        connections.remove(session.getId());
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        Connection connection = connections.get(session.getId());
        if (connection != null) {
            closeConnection(connection, CloseStatus.SERVER_ERROR);
        }
    }

    /**
     * 事务成功提交后才发送通知，网络发送交给单独的线程。
     */
    @TransactionalEventListener
    public void afterOrderCommit(OrderNotice notice) {
        try {
            executor.execute(() -> broadcast(notice, false));
        } catch (RejectedExecutionException ex) {
            log.warn("订单通知队列已满，订单 ID：{}，类型：{}", notice.orderId(), notice.type());
        }
    }

    /** MQ 消费线程直接广播，避免经过本地有界线程池再次丢弃任务。 */
    public void broadcast(OrderNotice notice) {
        broadcast(notice, true);
    }

    /** MQ 模式先完成权限查询再发送，查询失败时可以重试，不会让已通知的员工重复响铃。 */
    private void broadcast(OrderNotice notice, boolean precheck) {
        TextMessage message = new TextMessage(jsonMapper.writeValueAsString(notice));
        Map<Long, Boolean> allowedEmployees = new HashMap<>();
        var recipients = new java.util.ArrayList<Connection>();
        for (Connection connection : connections.values()) {
            EmployeeSession employee = connection.employee;
            if (employee == null) {
                continue;
            }
            if (!Instant.now().isBefore(employee.expiresAt())) {
                closeConnection(connection, CloseStatus.POLICY_VIOLATION);
                continue;
            }
            try {
                if (allowedEmployees.computeIfAbsent(employee.id(), this::canReceiveOrders)) {
                    recipients.add(connection);
                } else {
                    closeConnection(connection, CloseStatus.POLICY_VIOLATION);
                }
            } catch (RuntimeException ex) {
                if (precheck) throw ex;
                log.warn("订单通知发送失败，订单 ID：{}，员工 ID：{}", notice.orderId(), employee.id(), ex);
            }
        }
        for (Connection recipient : recipients) {
            if (Instant.now().isBefore(recipient.employee.expiresAt())) {
                send(recipient, message);
            }
        }
    }

    /** 订单通知只发给账号启用且具有订单权限的员工。 */
    private boolean canReceiveOrders(Long employeeId) {
        return AdminPermission.ORDERS.allows(employeeService.getEnabledAccess(employeeId));
    }

    /**
     * 清理认证超时的连接，并向有效连接发送心跳。
     */
    public void maintainConnections() {
        if (connections.isEmpty()) {
            return;
        }
        try {
            executor.execute(this::checkConnections);
        } catch (RejectedExecutionException ex) {
            log.debug("订单通知线程繁忙，跳过本次 WebSocket 心跳");
        }
    }

    private void checkConnections() {
        Instant now = Instant.now();
        for (Connection connection : connections.values()) {
            EmployeeSession employee = connection.employee;
            Instant deadline = employee == null ? connection.authenticationDeadline : employee.expiresAt();
            if (!now.isBefore(deadline)) {
                closeConnection(connection, CloseStatus.POLICY_VIOLATION);
            } else if (employee != null) {
                send(connection, new PingMessage());
            }
        }
    }

    private void send(Connection connection, WebSocketMessage<?> message) {
        try {
            connection.session.sendMessage(message);
        } catch (IOException | RuntimeException ex) {
            log.debug("WebSocket 发送失败，会话 ID：{}", connection.session.getId(), ex);
            closeConnection(connection, CloseStatus.SESSION_NOT_RELIABLE);
        }
    }

    private void closeConnection(Connection connection, CloseStatus status) {
        if (connections.remove(connection.session.getId(), connection)) {
            try {
                connection.session.close(status);
            } catch (IOException ex) {
                log.debug("WebSocket 关闭失败，会话 ID：{}", connection.session.getId(), ex);
            }
        }
    }

    private static final class Connection {
        private final ConcurrentWebSocketSessionDecorator session;
        private final Instant authenticationDeadline = Instant.now().plusSeconds(10);
        private volatile EmployeeSession employee;

        private Connection(WebSocketSession session) {
            this.session = new ConcurrentWebSocketSessionDecorator(session, 5_000, 64 * 1024);
        }
    }

    private record EmployeeSession(Long id, Instant expiresAt) {
    }
}

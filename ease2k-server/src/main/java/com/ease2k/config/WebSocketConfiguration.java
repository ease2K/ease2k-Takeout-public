package com.ease2k.config;

import com.ease2k.websocket.WebSocketServer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.util.StringUtils;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

@Configuration
@EnableScheduling
@EnableWebSocket
public class WebSocketConfiguration implements WebSocketConfigurer {

    private final WebSocketServer webSocketServer;
    private final String allowedOrigins;

    public WebSocketConfiguration(WebSocketServer webSocketServer,
                                  @Value("${ease2k.websocket.allowed-origins:}") String allowedOrigins) {
        this.webSocketServer = webSocketServer;
        this.allowedOrigins = allowedOrigins;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(webSocketServer, "/ws/orders")
                .setAllowedOrigins(StringUtils.tokenizeToStringArray(allowedOrigins, ","));
    }

    @Bean(defaultCandidate = false)
    public static ThreadPoolTaskExecutor orderNotificationExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(1);
        executor.setMaxPoolSize(1);
        executor.setQueueCapacity(100);
        executor.setThreadNamePrefix("order-notification-");
        return executor;
    }
}

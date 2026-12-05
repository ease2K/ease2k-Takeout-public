package com.ease2k.task;

import com.ease2k.websocket.WebSocketServer;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class WebSocketTask {

    private final WebSocketServer webSocketServer;

    /**
     * 定期发送心跳并清理过期连接。
     */
    @Scheduled(fixedDelay = 20_000)
    public void maintainConnections() {
        webSocketServer.maintainConnections();
    }
}

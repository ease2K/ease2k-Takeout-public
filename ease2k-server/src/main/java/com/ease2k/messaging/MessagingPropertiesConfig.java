package com.ease2k.messaging;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/** 配置对象始终可用，使未启用消息基础设施时接口仍能报告关闭状态。 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(MessagingProperties.class)
public class MessagingPropertiesConfig {
}

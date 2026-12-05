package com.ease2k;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.resilience.annotation.EnableResilientMethods;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.transaction.annotation.EnableTransactionManagement;

@SpringBootApplication
@EnableTransactionManagement //开启注解方式的事务管理
@EnableResilientMethods //支持联动更新遇到数据库锁冲突时重试
@EnableScheduling
@Slf4j
public class Ease2kApplication {
    public static void main(String[] args) {
        SpringApplication.run(Ease2kApplication.class, args);
        log.info("server started");
    }
}

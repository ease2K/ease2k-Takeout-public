package com.ease2k.config;

import com.ease2k.interceptor.JwtTokenAdminInterceptor;
import com.ease2k.interceptor.JwtTokenUserInterceptor;
import com.ease2k.service.ImageStorageService;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.extern.slf4j.Slf4j;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import tools.jackson.databind.DeserializationFeature;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * 配置类，注册web层相关组件
 */
@Configuration
@Slf4j
@RequiredArgsConstructor
public class WebMvcConfiguration implements WebMvcConfigurer {

    // 必需依赖由构造器统一注入。
    private final JwtTokenAdminInterceptor jwtTokenAdminInterceptor;

    private final ImageStorageService imageStorageService;

    private final JwtTokenUserInterceptor jwtTokenUserInterceptor;

    /**
     * 注册自定义拦截器
     *
     * @param registry
     */
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // 启动时仅在调试日志中记录拦截器注册。
        log.debug("开始注册自定义拦截器...");
        registry.addInterceptor(jwtTokenAdminInterceptor)
                .addPathPatterns("/admin/**")
                .excludePathPatterns("/admin/employee/login");

        registry.addInterceptor(jwtTokenUserInterceptor)
                .addPathPatterns("/user/**")
                .excludePathPatterns(
                        "/user/user/login",
                        "/user/user/h5/guest",
                        "/user/user/h5/start",
                        "/user/user/h5/redeem",
                        "/user/shop/status",
                        "/user/shop/delivery",
                        // 整份菜单与分类列表均允许匿名浏览。
                        "/user/menu",
                        "/user/category/list",
                        "/user/dish/list",
                        "/user/setmeal/list"
                );
     }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler(ImageStorageService.PUBLIC_PATH + "**")
                .addResourceLocations(imageStorageService.getResourceLocation());
    }

    @Bean
    public JsonMapperBuilderCustomizer applicationJsonCustomizer() {
        return builder -> builder.disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .withConfigOverride(LocalDate.class, config ->
                        config.setFormat(JsonFormat.Value.forPattern("yyyy-MM-dd")))
                .withConfigOverride(LocalDateTime.class, config ->
                        config.setFormat(JsonFormat.Value.forPattern("yyyy-MM-dd HH:mm")))
                .withConfigOverride(LocalTime.class, config ->
                        config.setFormat(JsonFormat.Value.forPattern("HH:mm:ss")));
    }
}

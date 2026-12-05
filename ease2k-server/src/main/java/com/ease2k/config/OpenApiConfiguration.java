package com.ease2k.config;

import com.ease2k.properties.JwtProperties;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfiguration {

    public static final String ADMIN_TOKEN_SCHEME = "adminToken";

    @Bean
    public OpenAPI openApi(JwtProperties jwtProperties) {
        SecurityScheme adminToken = new SecurityScheme()
                .type(SecurityScheme.Type.APIKEY)
                .in(SecurityScheme.In.HEADER)
                .name(jwtProperties.getAdminTokenName());

        return new OpenAPI()
                .info(new Info().title("ease2k-Takeout已实现接口").version("1.0"))
                .components(new Components().addSecuritySchemes(ADMIN_TOKEN_SCHEME, adminToken));
    }

}

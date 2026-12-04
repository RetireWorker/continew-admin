/*
 * Copyright (c) 2022-present Charles7c Authors. All Rights Reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package top.continew.admin.goview.config;

import org.springdoc.core.models.GroupedOpenApi;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import tools.jackson.databind.ObjectMapper;
import top.continew.admin.goview.auth.GoviewAuthInterceptor;
import top.continew.admin.goview.auth.GoviewTokenService;

/**
 * GoView 插件配置
 *
 * @author wyf
 * @since 5.0.0
 */
@Configuration
@EnableConfigurationProperties({GoviewProperties.class, GoviewDataSourceProperties.class})
public class GoviewConfiguration implements WebMvcConfigurer {

    private final GoviewProperties properties;
    private final String jwtSecretKey;
    private final ObjectMapper objectMapper;

    /**
     * 构造方法
     *
     * @param properties   插件配置
     * @param jwtSecretKey Sa-Token JWT 密钥
     * @param objectMapper JSON 序列化
     */
    public GoviewConfiguration(GoviewProperties properties,
        @Value("${sa-token.jwt-secret-key}") String jwtSecretKey, ObjectMapper objectMapper) {
        this.properties = properties;
        this.jwtSecretKey = jwtSecretKey;
        this.objectMapper = objectMapper;
    }

    /**
     * 令牌服务：签名密钥由 Sa-Token 的 JWT 密钥派生，不单独配置。
     *
     * @return 令牌服务
     */
    @Bean
    public GoviewTokenService goviewTokenService() {
        return new GoviewTokenService(jwtSecretKey, properties.getTokenTtl());
    }

    /**
     * API 文档分组配置。
     *
     * @return 分组
     */
    @Bean
    public GroupedOpenApi goviewModuleApi() {
        return GroupedOpenApi.builder().group("goview").displayName("GoView 大屏")
            .pathsToMatch("/goview/**").build();
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // 须晚于租户拦截器执行：租户拦截器用请求头 X-Tenant-Id 填充租户上下文，
        // 本拦截器在其后以令牌中的租户覆盖，保证运行时接口不信任前端租户头
        registry.addInterceptor(new GoviewAuthInterceptor(this.goviewTokenService(), objectMapper))
            .addPathPatterns("/goview/runtime/**");
    }
}

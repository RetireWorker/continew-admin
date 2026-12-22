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

package top.continew.admin.etl.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.web.client.RestTemplate;
import top.continew.admin.etl.annotation.ConditionalOnEnabledEtl;

/**
 * ETL 插件自动配置
 *
 * @author continew
 * @since 2026/7/21
 */
@Configuration
@ConditionalOnEnabledEtl
@ComponentScan("top.continew.admin.etl")
@EnableScheduling
@EnableConfigurationProperties(EtlPluginProperties.class)
public class EtlPluginConfiguration {

    /**
     * 构建 ETL 插件专用 RestTemplate
     *
     * @return RestTemplate
     */
    @Bean
    public RestTemplate etlRestTemplate() {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(java.time.Duration.ofSeconds(10));
        requestFactory.setReadTimeout(java.time.Duration.ofSeconds(30));
        return new RestTemplate(requestFactory);
    }
}

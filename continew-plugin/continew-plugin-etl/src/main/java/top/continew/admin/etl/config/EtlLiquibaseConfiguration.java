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

import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * ETL 插件 Liquibase 上下文配置
 *
 * @author continew
 * @since 2026/7/21
 */
@Configuration(proxyBeanMethods = false)
public class EtlLiquibaseConfiguration {

    private static final String DEFAULT_CONTEXT = "base";
    private static final String ETL_CONTEXT = "plugin-etl";

    /**
     * 动态配置 Liquibase 上下文
     *
     * @param environment Spring 环境变量
     * @return Bean 后置处理器
     */
    @Bean
    public BeanPostProcessor etlLiquibaseContextPostProcessor(Environment environment) {
        return new BeanPostProcessor() {

            @Override
            public Object postProcessBeforeInitialization(Object bean, String beanName) {
                if (!"liquibase.integration.spring.SpringLiquibase"
                    .equals(bean.getClass().getName())) {
                    return bean;
                }
                Set<String> contexts = parseContexts(getContexts(bean));
                contexts.add(DEFAULT_CONTEXT);
                if (environment.getProperty("continew.plugin.etl.enabled", Boolean.class, true)) {
                    contexts.add(ETL_CONTEXT);
                } else {
                    contexts.remove(ETL_CONTEXT);
                }
                setContexts(bean, String.join(",", contexts));
                return bean;
            }
        };
    }

    /**
     * 读取 Liquibase 当前上下文
     *
     * @param bean Liquibase Bean
     * @return 上下文字符串
     */
    private String getContexts(Object bean) {
        try {
            return (String) bean.getClass().getMethod("getContexts").invoke(bean);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("读取 Liquibase 上下文失败", e);
        }
    }

    /**
     * 写入 Liquibase 当前上下文
     *
     * @param bean     Liquibase Bean
     * @param contexts 上下文字符串
     */
    private void setContexts(Object bean, String contexts) {
        try {
            bean.getClass().getMethod("setContexts", String.class).invoke(bean, contexts);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("设置 Liquibase 上下文失败", e);
        }
    }

    /**
     * 解析上下文配置
     *
     * @param contexts 上下文字符串
     * @return 上下文集合
     */
    private Set<String> parseContexts(String contexts) {
        if (contexts == null || contexts.isBlank()) {
            return new LinkedHashSet<>();
        }
        return Arrays.stream(contexts.split(","))
            .map(String::trim)
            .filter(s -> !s.isEmpty())
            .collect(Collectors.toCollection(LinkedHashSet::new));
    }
}

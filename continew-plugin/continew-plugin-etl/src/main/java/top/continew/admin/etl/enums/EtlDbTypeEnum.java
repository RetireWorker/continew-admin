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

package top.continew.admin.etl.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import top.continew.starter.core.enums.BaseEnum;

/**
 * ETL 数据库类型枚举
 *
 * <p>
 * 前 7 项为 JDBC 数据库类型，后 5 项为非 JDBC 连接器类型（连接信息存放于数据源的 ext_config_json 字段，
 * 不使用 host/port/jdbcUrl 等 JDBC 字段）。
 * </p>
 *
 * @author continew
 * @since 2026/7/21
 */
@Getter
@RequiredArgsConstructor
public enum EtlDbTypeEnum implements BaseEnum<String> {

    ORACLE("oracle", "Oracle"),
    DAMENG("dameng", "达梦"),
    MYSQL("mysql", "MySQL"),
    POSTGRESQL("postgresql", "PostgreSQL"),
    SQLSERVER("sqlserver", "SQLServer"),
    KINGBASE("kingbase", "人大金仓"),
    OPENGAUSS("opengauss", "华为高斯"),

    /**
     * 非 JDBC：Kafka 消息队列
     */
    KAFKA("kafka", "Kafka"),
    /**
     * 非 JDBC：Elasticsearch
     */
    ELASTICSEARCH("elasticsearch", "Elasticsearch"),
    /**
     * 非 JDBC：文件（CSV/JSON）
     */
    FILE("file", "文件"),
    /**
     * 非 JDBC：HTTP 接口
     */
    HTTP("http", "HTTP"),
    /**
     * 非 JDBC：RabbitMQ 消息队列
     */
    RABBITMQ("rabbitmq", "RabbitMQ");

    private final String value;
    private final String description;

    /**
     * 是否为 JDBC 数据库类型
     * <p>
     * JDBC 类型使用 host/port/databaseName/jdbcUrl/username/password 字段承载连接信息，
     * 支持连接测试、表结构与字段元数据查询、DDL 生成等 JDBC 专属能力。
     * </p>
     *
     * @return true：JDBC 数据库类型；false：非 JDBC 连接器类型
     */
    public boolean isJdbc() {
        return this != KAFKA && this != ELASTICSEARCH && this != FILE && this != HTTP
            && this != RABBITMQ;
    }
}

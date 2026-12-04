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

package top.continew.admin.goview.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import top.continew.starter.core.enums.BaseEnum;

/**
 * GoView 外部数据源库型
 *
 * @author wyf
 * @since 5.0.0
 */
@Getter
@RequiredArgsConstructor
public enum GoviewDataSourceTypeEnum implements BaseEnum<String> {

    /**
     * MySQL
     */
    MYSQL("MYSQL", "MySQL", "com.mysql.cj.jdbc.Driver", "jdbc:mysql://"),

    /**
     * PostgreSQL
     */
    POSTGRESQL("POSTGRESQL", "PostgreSQL", "org.postgresql.Driver", "jdbc:postgresql://"),

    /**
     * Oracle
     */
    ORACLE("ORACLE", "Oracle", "oracle.jdbc.OracleDriver", "jdbc:oracle:thin:@"),

    /**
     * 达梦
     */
    DM("DM", "达梦", "dm.jdbc.driver.DmDriver", "jdbc:dm://");

    private final String value;
    private final String description;
    private final String driverClassName;
    private final String urlPrefix;

    /**
     * 根据库型取枚举。
     *
     * @param value 库型
     * @return 枚举，传入值不合法时返回 {@code null}
     */
    public static GoviewDataSourceTypeEnum of(String value) {
        for (GoviewDataSourceTypeEnum type : values()) {
            if (type.value.equals(value)) {
                return type;
            }
        }
        return null;
    }
}

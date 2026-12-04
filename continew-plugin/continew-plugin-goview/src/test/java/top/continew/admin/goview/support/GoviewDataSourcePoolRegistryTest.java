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

package top.continew.admin.goview.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import top.continew.admin.goview.enums.GoviewDataSourceTypeEnum;
import top.continew.admin.goview.model.entity.GoviewDataSourceDO;

/**
 * GoView 数据源连接池注册表测试
 *
 * @author wyf
 * @since 5.0.0
 */
class GoviewDataSourcePoolRegistryTest {

    private GoviewDataSourcePoolRegistry registry;
    private GoviewDataSourceDO dataSource;

    @BeforeEach
    void setUp() {
        registry = new GoviewDataSourcePoolRegistry();
        dataSource = new GoviewDataSourceDO();
        dataSource.setId(1L);
        dataSource.setDbType(GoviewDataSourceTypeEnum.MYSQL);
        dataSource.setJdbcUrl("jdbc:mysql://127.0.0.1:3306/sales");
        dataSource.setUsername("reader");
        dataSource.setPassword("secret");
        dataSource.setPoolSize(2);
    }

    @Test
    void shouldReusePoolForSameConfiguration() {
        HikariDataSource first = registry.getOrCreate(dataSource);
        HikariDataSource second = registry.getOrCreate(dataSource);

        assertThat(second).isSameAs(first);
        assertThat(first.getMaximumPoolSize()).isEqualTo(2);
        assertThat(first.isReadOnly()).isTrue();
        registry.destroy();
    }

    @Test
    void shouldReplaceAndClosePoolWhenConfigurationChanges() {
        HikariDataSource first = registry.getOrCreate(dataSource);
        dataSource.setJdbcUrl("jdbc:mysql://127.0.0.1:3307/sales");

        HikariDataSource second = registry.getOrCreate(dataSource);

        assertThat(second).isNotSameAs(first);
        assertThat(first.isClosed()).isTrue();
        registry.destroy();
    }

    @Test
    void shouldClosePoolOnEvict() {
        HikariDataSource pool = registry.getOrCreate(dataSource);

        registry.evict(1L);

        assertThat(pool.isClosed()).isTrue();
    }

    @Test
    void shouldCloseStandalonePool() {
        HikariDataSource pool = registry.createStandalone(dataSource, 1000);

        assertThat(pool.getMaximumPoolSize()).isEqualTo(1);
        assertThat(pool.isReadOnly()).isTrue();
        pool.close();
    }

    @Test
    void shouldCloseAllPoolsOnDestroy() {
        HikariDataSource first = registry.getOrCreate(dataSource);
        dataSource.setId(2L);
        HikariDataSource second = registry.getOrCreate(dataSource);

        registry.destroy();

        assertThat(first.isClosed()).isTrue();
        assertThat(second.isClosed()).isTrue();
    }
}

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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.namedparam.NamedParameterUtils;
import top.continew.admin.common.enums.DisEnableStatusEnum;
import top.continew.admin.goview.config.GoviewDataSourceProperties;
import top.continew.admin.goview.enums.GoviewDataSourceTypeEnum;
import top.continew.admin.goview.exception.GoviewException;
import top.continew.admin.goview.model.entity.GoviewDataSourceDO;
import top.continew.admin.goview.model.entity.GoviewDatasetDO;
import top.continew.admin.goview.model.resp.GoviewDatasetPreviewResp;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLTransientConnectionException;
import java.util.List;
import java.util.Map;

/**
 * GoView 数据集执行器测试
 *
 * @author wyf
 * @since 5.0.0
 */
class GoviewDatasetExecutorTest {

    private GoviewDataSourcePoolRegistry poolRegistry;
    private GoviewDatasetExecutor executor;
    private GoviewDataSourceDO dataSource;
    private HikariDataSource pool;
    private Connection connection;
    private PreparedStatement statement;
    private ResultSet resultSet;
    private ResultSetMetaData metaData;

    @BeforeEach
    void setUp() throws Exception {
        poolRegistry = mock(GoviewDataSourcePoolRegistry.class);
        GoviewDataSourceProperties properties = new GoviewDataSourceProperties();
        properties.setAllowedNetworks(List.of("127.0.0.1/32"));
        executor = new GoviewDatasetExecutor(poolRegistry, properties);
        dataSource = new GoviewDataSourceDO();
        dataSource.setId(1L);
        dataSource.setDbType(GoviewDataSourceTypeEnum.MYSQL);
        dataSource.setJdbcUrl("jdbc:mysql://127.0.0.1:3306/sales");
        dataSource.setUsername("reader");
        dataSource.setPassword("pwd");
        dataSource.setPoolSize(2);
        dataSource.setQueryTimeout(2);
        dataSource.setStatus(DisEnableStatusEnum.ENABLE);
        pool = mock(HikariDataSource.class);
        connection = mock(Connection.class);
        statement = mock(PreparedStatement.class);
        resultSet = mock(ResultSet.class);
        metaData = mock(ResultSetMetaData.class);
        when(poolRegistry.getOrCreate(dataSource)).thenReturn(pool);
        when(pool.getConnection()).thenReturn(connection);
        when(connection.prepareStatement(anyString())).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(resultSet);
        when(resultSet.getMetaData()).thenReturn(metaData);
        when(metaData.getColumnCount()).thenReturn(2);
        when(metaData.getColumnLabel(1)).thenReturn("region");
        when(metaData.getColumnLabel(2)).thenReturn("amount");
        when(metaData.getColumnTypeName(1)).thenReturn("VARCHAR");
        when(metaData.getColumnTypeName(2)).thenReturn("INTEGER");
    }

    @Test
    void shouldExecuteWithTimeoutAndRowLimit() throws Exception {
        when(resultSet.next()).thenReturn(true, true, false);
        when(resultSet.getObject(1)).thenReturn("华东", "华北");
        when(resultSet.getObject(2)).thenReturn(100, 200);
        when(resultSet.wasNull()).thenReturn(false);

        GoviewDatasetPreviewResp result =
            executor.execute(dataSource, dataset(10), Map.of("minAmount", 100));

        assertThat(result.getColumns()).extracting(GoviewDatasetPreviewResp.Column::name)
            .containsExactly("region", "amount");
        assertThat(result.getRows()).hasSize(2);
        assertThat(result.getRows().get(0)).containsEntry("region", "华东").containsEntry("amount",
            100);
        assertThat(result.getTruncated()).isFalse();
        verify(statement).setQueryTimeout(2);
        verify(statement).setMaxRows(11);
        verify(statement).setFetchSize(500);
        verify(statement).setObject(1, 100);
    }

    @Test
    void shouldReturnColumnsWhenResultIsEmpty() throws Exception {
        when(resultSet.next()).thenReturn(false);

        GoviewDatasetPreviewResp result =
            executor.execute(dataSource, dataset(10), Map.of("minAmount", 100));

        assertThat(result.getColumns()).hasSize(2);
        assertThat(result.getRows()).isEmpty();
        assertThat(result.getTruncated()).isFalse();
    }

    @Test
    void shouldMarkResultTruncatedAtMaxRows() throws Exception {
        when(resultSet.next()).thenReturn(true, true, true);
        when(resultSet.getObject(1)).thenReturn("华东", "华北", "华南");
        when(resultSet.getObject(2)).thenReturn(100, 200, 300);
        when(resultSet.wasNull()).thenReturn(false);

        GoviewDatasetPreviewResp result =
            executor.execute(dataSource, dataset(2), Map.of("minAmount", 100));

        assertThat(result.getRows()).hasSize(2);
        assertThat(result.getTruncated()).isTrue();
        verify(statement).setMaxRows(3);
    }

    @Test
    void shouldRejectWriteSqlBeforeUsingPool() {
        GoviewDatasetDO dataset = dataset(10);
        dataset.setSqlText("UPDATE sales SET amount = 0");

        assertThatThrownBy(() -> executor.execute(dataSource, dataset, Map.of()))
            .isInstanceOf(GoviewException.class)
            .hasMessageContaining("仅允许只读查询");
        verify(poolRegistry, never()).getOrCreate(any());
    }

    @Test
    void shouldReturn429WhenPoolIsExhausted() throws Exception {
        when(pool.getConnection())
            .thenThrow(new SQLTransientConnectionException("Connection is not available"));

        GoviewException exception = org.junit.jupiter.api.Assertions.assertThrows(
            GoviewException.class,
            () -> executor.execute(dataSource, dataset(10), Map.of("minAmount", 100)));

        assertThat(exception.getHttpStatus()).isEqualTo(429);
    }

    @Test
    void shouldRejectMissingRequiredParameterBeforeUsingPool() {
        assertThatThrownBy(() -> executor.execute(dataSource, dataset(10), Map.of()))
            .isInstanceOf(GoviewException.class)
            .hasMessage("参数缺失：minAmount");
        verify(poolRegistry, never()).getOrCreate(any());
    }

    @Test
    void shouldParsePostgresTypeCastWithoutTreatingItAsParameter() {
        Object[] values = NamedParameterUtils.buildValueArray(
            "SELECT * FROM sales WHERE created_at >= :start::timestamp", Map.of("start",
                "2026-01-01 00:00:00"));

        assertThat(values).containsExactly("2026-01-01 00:00:00");
    }

    private GoviewDatasetDO dataset(int maxRows) {
        GoviewDatasetDO dataset = new GoviewDatasetDO();
        dataset.setId(2L);
        dataset.setTenantId(0L);
        dataset.setDatasourceId(1L);
        dataset.setCode("sales_by_region");
        dataset.setName("按区域统计销售");
        dataset.setSqlText("SELECT region, amount FROM sales WHERE amount >= :minAmount");
        dataset.setParamsJson("[{\"name\":\"minAmount\",\"type\":\"number\",\"required\":true}]");
        dataset.setMaxRows(maxRows);
        dataset.setCacheSeconds(0);
        dataset.setStatus(DisEnableStatusEnum.ENABLE);
        return dataset;
    }
}

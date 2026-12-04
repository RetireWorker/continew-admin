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

package top.continew.admin.goview.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import top.continew.admin.common.enums.DisEnableStatusEnum;
import top.continew.admin.common.util.SecureUtils;
import top.continew.admin.goview.config.GoviewDataSourceProperties;
import top.continew.admin.goview.enums.GoviewDataSourceTypeEnum;
import top.continew.admin.goview.exception.GoviewException;
import top.continew.admin.goview.mapper.GoviewDataSourceMapper;
import top.continew.admin.goview.mapper.GoviewDatasetMapper;
import top.continew.admin.goview.model.entity.GoviewDataSourceDO;
import top.continew.admin.goview.model.query.GoviewDataSourceQuery;
import top.continew.admin.goview.model.req.GoviewDataSourceReq;
import top.continew.admin.goview.model.req.GoviewDataSourceTestReq;
import top.continew.admin.goview.model.req.GoviewDataSourceUpdateReq;
import top.continew.admin.goview.model.resp.GoviewDataSourceResp;
import top.continew.admin.goview.model.resp.GoviewTestConnectionResp;
import top.continew.admin.goview.service.impl.GoviewDataSourceServiceImpl;
import top.continew.admin.goview.support.GoviewDataSourcePoolRegistry;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.SQLInvalidAuthorizationSpecException;
import java.util.List;

/**
 * GoView 数据源业务测试
 *
 * @author wyf
 * @since 5.0.0
 */
class GoviewDataSourceServiceTest {

    private static final long TENANT_ID = 0L;
    private static final long USER_ID = 1L;
    private static final long DATA_SOURCE_ID = 10L;

    private GoviewDataSourceMapper baseMapper;
    private GoviewDatasetMapper datasetMapper;
    private GoviewDataSourcePoolRegistry poolRegistry;
    private GoviewDataSourceServiceImpl service;

    @BeforeEach
    void setUp() {
        baseMapper = mock(GoviewDataSourceMapper.class);
        datasetMapper = mock(GoviewDatasetMapper.class);
        poolRegistry = mock(GoviewDataSourcePoolRegistry.class);
        GoviewDataSourceProperties properties = new GoviewDataSourceProperties();
        properties.setAllowedNetworks(List.of("127.0.0.1/32", "10.0.0.0/8"));
        service = new GoviewDataSourceServiceImpl(baseMapper, datasetMapper, poolRegistry,
            properties);
    }

    @Test
    void shouldDecryptPasswordWhenCreating() {
        try (MockedStatic<SecureUtils> secureUtils = mockStatic(SecureUtils.class)) {
            secureUtils.when(() -> SecureUtils
                .decryptPasswordByRsaPrivateKey(anyString(), anyString())).thenReturn("plain-pwd");
            when(baseMapper.countByCode(TENANT_ID, "sales", null)).thenReturn(0L);
            when(baseMapper.insert(any(GoviewDataSourceDO.class))).thenAnswer(invocation -> {
                GoviewDataSourceDO dataSource = invocation.getArgument(0);
                dataSource.setId(DATA_SOURCE_ID);
                return 1;
            });

            Long id = service.create(createRequest(), TENANT_ID, USER_ID);

            assertThat(id).isEqualTo(DATA_SOURCE_ID);
            ArgumentCaptor<GoviewDataSourceDO> captor =
                ArgumentCaptor.forClass(GoviewDataSourceDO.class);
            verify(baseMapper).insert(captor.capture());
            assertThat(captor.getValue().getPassword()).isEqualTo("plain-pwd");
            assertThat(captor.getValue().getTenantId()).isEqualTo(TENANT_ID);
            assertThat(captor.getValue().getCreateUser()).isEqualTo(USER_ID);
        }
    }

    @Test
    void shouldRejectBlankPasswordWhenCreating() {
        GoviewDataSourceReq req = createRequest();
        req.setPassword(null);

        GoviewException exception =
            assertThrows(GoviewException.class, () -> service.create(req, TENANT_ID, USER_ID));

        assertThat(exception.getMessage()).isEqualTo("密码不能为空");
    }

    @Test
    void shouldRejectAddressOutsideWhitelistWhenCreating() {
        GoviewDataSourceReq req = createRequest();
        req.setJdbcUrl("jdbc:mysql://8.8.8.8:3306/sales");

        assertThatThrownBy(() -> service.create(req, TENANT_ID, USER_ID))
            .isInstanceOf(GoviewException.class)
            .hasMessageContaining("不在允许的网段内");
    }

    @Test
    void shouldKeepOldPasswordWhenUpdatePasswordIsBlank() {
        GoviewDataSourceDO existing = existingDataSource();
        when(baseMapper.selectByIdAndTenant(DATA_SOURCE_ID, TENANT_ID)).thenReturn(existing);
        when(baseMapper.countByCode(TENANT_ID, "sales", DATA_SOURCE_ID)).thenReturn(0L);
        when(baseMapper.updateById(any(GoviewDataSourceDO.class))).thenReturn(1);
        GoviewDataSourceUpdateReq req = updateRequest();
        req.setPassword(null);

        service.update(req, TENANT_ID, USER_ID);

        ArgumentCaptor<GoviewDataSourceDO> captor =
            ArgumentCaptor.forClass(GoviewDataSourceDO.class);
        verify(baseMapper).updateById(captor.capture());
        assertThat(captor.getValue().getPassword()).isEqualTo("old-pwd");
        verify(poolRegistry).evict(DATA_SOURCE_ID);
    }

    @Test
    void shouldReturn404WhenUpdatingCrossTenantDataSource() {
        when(baseMapper.selectByIdAndTenant(DATA_SOURCE_ID, TENANT_ID)).thenReturn(null);

        GoviewException exception = assertThrows(GoviewException.class,
            () -> service.update(updateRequest(), TENANT_ID, USER_ID));

        assertThat(exception.getHttpStatus()).isEqualTo(404);
    }

    @Test
    void shouldRejectDeletingReferencedDataSource() {
        when(baseMapper.selectByIdAndTenant(DATA_SOURCE_ID, TENANT_ID))
            .thenReturn(existingDataSource());
        when(datasetMapper.countByDatasource(TENANT_ID, DATA_SOURCE_ID)).thenReturn(2L);

        GoviewException exception = assertThrows(GoviewException.class,
            () -> service.delete(DATA_SOURCE_ID, TENANT_ID, USER_ID));

        assertThat(exception.getMessage()).contains("2 个数据集");
        verify(baseMapper, never()).markDeleted(anyLong(), anyLong(), anyLong(), any());
    }

    @Test
    void shouldHidePasswordInPageResponse() {
        Page<GoviewDataSourceDO> page = new Page<>(1, 10, 1);
        page.setRecords(List.of(existingDataSource()));
        when(baseMapper.selectDataSourcePage(any(), eq(TENANT_ID), isNull())).thenReturn(page);
        GoviewDataSourceQuery query = new GoviewDataSourceQuery();

        Page<GoviewDataSourceResp> result = service.page(query, TENANT_ID);

        assertThat(result.getRecords()).hasSize(1);
        assertThat(result.getRecords().get(0).getHasPassword()).isTrue();
    }

    @Test
    void shouldTestConnectionWithStoredPassword() throws Exception {
        when(baseMapper.selectByIdAndTenant(DATA_SOURCE_ID, TENANT_ID))
            .thenReturn(existingDataSource());
        HikariDataSource pool = mock(HikariDataSource.class);
        Connection connection = mock(Connection.class);
        DatabaseMetaData metaData = mock(DatabaseMetaData.class);
        when(poolRegistry.createStandalone(any(), eq(5000L))).thenReturn(pool);
        when(pool.getConnection()).thenReturn(connection);
        when(connection.getMetaData()).thenReturn(metaData);
        when(metaData.getDatabaseProductName()).thenReturn("MySQL");

        GoviewTestConnectionResp response = service.testConnection(DATA_SOURCE_ID, TENANT_ID);

        assertThat(response.success()).isTrue();
        assertThat(response.message()).isEqualTo("连接成功");
    }

    @Test
    void shouldReportInvalidCredentialsWithoutLeakingPassword() throws Exception {
        when(baseMapper.selectByIdAndTenant(DATA_SOURCE_ID, TENANT_ID))
            .thenReturn(existingDataSource());
        HikariDataSource pool = mock(HikariDataSource.class);
        when(poolRegistry.createStandalone(any(), eq(5000L))).thenReturn(pool);
        when(pool.getConnection())
            .thenThrow(new SQLInvalidAuthorizationSpecException("Access denied"));

        GoviewTestConnectionResp response = service.testConnection(DATA_SOURCE_ID, TENANT_ID);

        assertThat(response.success()).isFalse();
        assertThat(response.message()).isEqualTo("账号或密码错误");
        assertThat(response.message()).doesNotContain("old-pwd");
    }

    @Test
    void shouldRequirePasswordForUnsavedConnectionTest() {
        GoviewDataSourceTestReq req = new GoviewDataSourceTestReq();
        req.setDbType(GoviewDataSourceTypeEnum.MYSQL);
        req.setJdbcUrl("jdbc:mysql://127.0.0.1:3306/sales");
        req.setUsername("reader");
        req.setPoolSize(1);
        req.setQueryTimeout(5);
        req.setStatus(DisEnableStatusEnum.ENABLE);

        GoviewException exception = assertThrows(GoviewException.class,
            () -> service.testConnection(req, TENANT_ID));

        assertThat(exception.getMessage()).isEqualTo("密码不能为空");
    }

    @Test
    void shouldFallbackToStoredPasswordForUnsavedConnectionTest() throws Exception {
        when(baseMapper.selectByIdAndTenant(DATA_SOURCE_ID, TENANT_ID))
            .thenReturn(existingDataSource());
        HikariDataSource pool = mock(HikariDataSource.class);
        Connection connection = mock(Connection.class);
        DatabaseMetaData metaData = mock(DatabaseMetaData.class);
        when(poolRegistry.createStandalone(any(), eq(5000L))).thenReturn(pool);
        when(pool.getConnection()).thenReturn(connection);
        when(connection.getMetaData()).thenReturn(metaData);
        when(metaData.getDatabaseProductName()).thenReturn("MySQL");
        GoviewDataSourceTestReq req = new GoviewDataSourceTestReq();
        req.setDatasourceId(DATA_SOURCE_ID);
        req.setDbType(GoviewDataSourceTypeEnum.MYSQL);
        req.setJdbcUrl("jdbc:mysql://127.0.0.1:3306/sales");
        req.setUsername("reader");
        req.setPoolSize(1);
        req.setQueryTimeout(5);
        req.setStatus(DisEnableStatusEnum.ENABLE);

        GoviewTestConnectionResp response = service.testConnection(req, TENANT_ID);

        assertThat(response.success()).isTrue();
        ArgumentCaptor<GoviewDataSourceDO> captor =
            ArgumentCaptor.forClass(GoviewDataSourceDO.class);
        verify(poolRegistry).createStandalone(captor.capture(), eq(5000L));
        assertThat(captor.getValue().getPassword()).isEqualTo("old-pwd");
    }

    @Test
    void shouldRejectAddressOutsideWhitelistWhenTesting() {
        when(baseMapper.selectByIdAndTenant(DATA_SOURCE_ID, TENANT_ID))
            .thenReturn(existingDataSource());
        GoviewDataSourceTestReq req = new GoviewDataSourceTestReq();
        req.setDatasourceId(DATA_SOURCE_ID);
        req.setDbType(GoviewDataSourceTypeEnum.MYSQL);
        req.setJdbcUrl("jdbc:mysql://8.8.8.8:3306/sales");
        req.setUsername("reader");
        req.setPassword(null);
        req.setPoolSize(1);
        req.setQueryTimeout(5);
        req.setStatus(DisEnableStatusEnum.ENABLE);

        GoviewTestConnectionResp response = service.testConnection(req, TENANT_ID);

        assertThat(response.success()).isFalse();
        assertThat(response.message()).contains("不在允许的网段内");
    }

    private GoviewDataSourceReq createRequest() {
        GoviewDataSourceReq req = new GoviewDataSourceReq();
        req.setName("销售库");
        req.setCode("sales");
        req.setDbType(GoviewDataSourceTypeEnum.MYSQL);
        req.setJdbcUrl("jdbc:mysql://127.0.0.1:3306/sales");
        req.setUsername("reader");
        req.setPassword("cipher");
        req.setPoolSize(2);
        req.setQueryTimeout(5);
        req.setStatus(DisEnableStatusEnum.ENABLE);
        req.setRemarks("测试");
        return req;
    }

    private GoviewDataSourceUpdateReq updateRequest() {
        GoviewDataSourceUpdateReq req = new GoviewDataSourceUpdateReq();
        req.setId(DATA_SOURCE_ID);
        req.setName("销售库");
        req.setCode("sales");
        req.setDbType(GoviewDataSourceTypeEnum.MYSQL);
        req.setJdbcUrl("jdbc:mysql://127.0.0.1:3306/sales");
        req.setUsername("reader");
        req.setPassword("cipher");
        req.setPoolSize(2);
        req.setQueryTimeout(5);
        req.setStatus(DisEnableStatusEnum.ENABLE);
        return req;
    }

    private GoviewDataSourceDO existingDataSource() {
        GoviewDataSourceDO dataSource = new GoviewDataSourceDO();
        dataSource.setId(DATA_SOURCE_ID);
        dataSource.setTenantId(TENANT_ID);
        dataSource.setName("销售库");
        dataSource.setCode("sales");
        dataSource.setDbType(GoviewDataSourceTypeEnum.MYSQL);
        dataSource.setJdbcUrl("jdbc:mysql://127.0.0.1:3306/sales");
        dataSource.setUsername("reader");
        dataSource.setPassword("old-pwd");
        dataSource.setPoolSize(2);
        dataSource.setQueryTimeout(5);
        dataSource.setStatus(DisEnableStatusEnum.ENABLE);
        return dataSource;
    }
}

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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import top.continew.admin.common.enums.DisEnableStatusEnum;
import top.continew.admin.goview.auth.GoviewPrincipal;
import top.continew.admin.goview.auth.GoviewScope;
import top.continew.admin.goview.enums.GoviewCategoryBizTypeEnum;
import top.continew.admin.goview.enums.GoviewDataSourceTypeEnum;
import top.continew.admin.goview.exception.GoviewDataSourceConfigException;
import top.continew.admin.goview.exception.GoviewException;
import top.continew.admin.goview.mapper.GoviewDataSourceMapper;
import top.continew.admin.goview.mapper.GoviewDatasetMapper;
import top.continew.admin.goview.model.entity.GoviewDataSourceDO;
import top.continew.admin.goview.model.entity.GoviewDatasetDO;
import top.continew.admin.goview.model.query.GoviewDatasetQuery;
import top.continew.admin.goview.model.req.GoviewDatasetParamReq;
import top.continew.admin.goview.model.req.GoviewDatasetReq;
import top.continew.admin.goview.model.req.GoviewDatasetUpdateReq;
import top.continew.admin.goview.model.resp.GoviewDatasetPreviewResp;
import top.continew.admin.goview.model.resp.GoviewDatasetResp;
import top.continew.admin.goview.service.impl.GoviewDatasetServiceImpl;
import top.continew.admin.goview.support.GoviewDatasetExecutor;

import java.util.List;
import java.util.Map;

/**
 * GoView 数据集业务测试
 *
 * @author wyf
 * @since 5.0.0
 */
class GoviewDatasetServiceTest {

    private static final long TENANT_ID = 0L;
    private static final long OTHER_TENANT_ID = 9L;
    private static final long USER_ID = 1L;
    private static final long DATASET_ID = 30L;
    private static final long DATA_SOURCE_ID = 20L;
    private static final long CATEGORY_ID = 40L;

    private GoviewDatasetMapper baseMapper;
    private GoviewDataSourceMapper dataSourceMapper;
    private GoviewDatasetExecutor executor;
    private GoviewCategoryService categoryService;
    private GoviewDatasetServiceImpl service;
    private GoviewPrincipal principal;

    @BeforeEach
    void setUp() {
        baseMapper = mock(GoviewDatasetMapper.class);
        dataSourceMapper = mock(GoviewDataSourceMapper.class);
        executor = mock(GoviewDatasetExecutor.class);
        categoryService = mock(GoviewCategoryService.class);
        service = new GoviewDatasetServiceImpl(baseMapper, dataSourceMapper, executor,
            categoryService);
        principal = new GoviewPrincipal(USER_ID, TENANT_ID, GoviewScope.DESIGN, null);
    }

    @Test
    void shouldRejectUpdateSqlWhenCreating() {
        when(dataSourceMapper.selectByIdAndTenant(DATA_SOURCE_ID, TENANT_ID))
            .thenReturn(dataSource());
        when(baseMapper.countByCode(TENANT_ID, "sales_by_region", null)).thenReturn(0L);
        GoviewDatasetReq req = createRequest();
        req.setSqlText("UPDATE sales SET amount = 0");

        GoviewException exception =
            assertThrows(GoviewException.class, () -> service.create(req, TENANT_ID, USER_ID));

        assertThat(exception.getMessage()).contains("仅允许只读查询");
    }

    @Test
    void shouldRejectDuplicateParameterNames() {
        when(dataSourceMapper.selectByIdAndTenant(DATA_SOURCE_ID, TENANT_ID))
            .thenReturn(dataSource());
        when(baseMapper.countByCode(TENANT_ID, "sales_by_region", null)).thenReturn(0L);
        GoviewDatasetReq req = createRequest();
        req.setParams(List.of(param("year", true), param("year", false)));

        GoviewException exception =
            assertThrows(GoviewException.class, () -> service.create(req, TENANT_ID, USER_ID));

        assertThat(exception.getMessage()).contains("参数名重复");
    }

    @Test
    void shouldSerializeDeclaredParameters() {
        when(dataSourceMapper.selectByIdAndTenant(DATA_SOURCE_ID, TENANT_ID))
            .thenReturn(dataSource());
        when(baseMapper.countByCode(TENANT_ID, "sales_by_region", null)).thenReturn(0L);
        when(baseMapper.insert(any(GoviewDatasetDO.class))).thenAnswer(invocation -> {
            GoviewDatasetDO dataset = invocation.getArgument(0);
            dataset.setId(DATASET_ID);
            return 1;
        });

        Long id = service.create(createRequest(), TENANT_ID, USER_ID);

        assertThat(id).isEqualTo(DATASET_ID);
        ArgumentCaptor<GoviewDatasetDO> captor = ArgumentCaptor.forClass(GoviewDatasetDO.class);
        verify(baseMapper).insert(captor.capture());
        assertThat(captor.getValue().getParamsJson()).contains("year").contains("number");
        assertThat(captor.getValue().getTenantId()).isEqualTo(TENANT_ID);
    }

    @Test
    void shouldDeserializeParametersInPageResponse() {
        GoviewDatasetDO dataset = dataset();
        dataset.setParamsJson("[{\"name\":\"year\",\"type\":\"number\",\"required\":true}]");
        Page<GoviewDatasetDO> page = new Page<>(1, 10, 1);
        page.setRecords(List.of(dataset));
        when(baseMapper.selectDatasetPage(any(), eq(TENANT_ID), isNull(), isNull(), isNull()))
            .thenReturn(page);

        Page<GoviewDatasetResp> result = service.page(new GoviewDatasetQuery(), TENANT_ID);

        assertThat(result.getRecords()).hasSize(1);
        assertThat(result.getRecords().get(0).getParams()).hasSize(1);
        assertThat(result.getRecords().get(0).getParams().get(0).getName()).isEqualTo("year");
    }

    @Test
    void shouldAssignCategoryWhenUpdatingDataset() {
        GoviewDatasetUpdateReq req = this.updateRequest(CATEGORY_ID);
        when(baseMapper.selectByIdAndTenant(DATASET_ID, TENANT_ID)).thenReturn(dataset());
        when(dataSourceMapper.selectByIdAndTenant(DATA_SOURCE_ID, TENANT_ID))
            .thenReturn(dataSource());
        when(baseMapper.countByCode(TENANT_ID, "sales_by_region", DATASET_ID)).thenReturn(0L);
        when(baseMapper.updateById(any(GoviewDatasetDO.class))).thenReturn(1);
        when(categoryService.resolveCategoryId(CATEGORY_ID, GoviewCategoryBizTypeEnum.DATASET,
            TENANT_ID)).thenReturn(CATEGORY_ID);

        service.update(req, TENANT_ID, USER_ID);

        verify(baseMapper).updateCategory(eq(DATASET_ID), eq(TENANT_ID), eq(CATEGORY_ID),
            eq(USER_ID), any());
    }

    @Test
    void shouldClearCategoryWhenUpdatingDatasetWithZero() {
        GoviewDatasetUpdateReq req = this.updateRequest(0L);
        when(baseMapper.selectByIdAndTenant(DATASET_ID, TENANT_ID)).thenReturn(dataset());
        when(dataSourceMapper.selectByIdAndTenant(DATA_SOURCE_ID, TENANT_ID))
            .thenReturn(dataSource());
        when(baseMapper.countByCode(TENANT_ID, "sales_by_region", DATASET_ID)).thenReturn(0L);
        when(baseMapper.updateById(any(GoviewDatasetDO.class))).thenReturn(1);

        service.update(req, TENANT_ID, USER_ID);

        verify(baseMapper).updateCategory(eq(DATASET_ID), eq(TENANT_ID), isNull(), eq(USER_ID),
            any());
    }

    @Test
    void shouldPreviewThroughExecutor() {
        when(baseMapper.selectByIdAndTenant(DATASET_ID, TENANT_ID)).thenReturn(dataset());
        when(dataSourceMapper.selectByIdAndTenant(DATA_SOURCE_ID, TENANT_ID))
            .thenReturn(dataSource());
        GoviewDatasetPreviewResp preview = GoviewDatasetPreviewResp.builder()
            .columns(List.of(new GoviewDatasetPreviewResp.Column("region", "VARCHAR")))
            .rows(List.of(Map.of("region", "华东")))
            .truncated(false)
            .build();
        when(executor.execute(any(), any(), any())).thenReturn(preview);

        GoviewDatasetPreviewResp response =
            service.preview(DATASET_ID, Map.of("year", 2026), TENANT_ID);

        assertThat(response.getColumns()).hasSize(1);
        assertThat(response.getRows()).hasSize(1);
        verify(executor).execute(any(), any(), eq(Map.of("year", 2026)));
    }

    @Test
    void shouldReturn404WhenPreviewingCrossTenantDataset() {
        when(baseMapper.selectByIdAndTenant(DATASET_ID, OTHER_TENANT_ID)).thenReturn(null);

        GoviewException exception =
            assertThrows(GoviewException.class,
                () -> service.preview(DATASET_ID, Map.of(), OTHER_TENANT_ID));

        assertThat(exception.getHttpStatus()).isEqualTo(404);
    }

    @Test
    void shouldReturn404WhenRuntimeCodeMissing() {
        when(baseMapper.selectByCode("missing", TENANT_ID)).thenReturn(null);

        GoviewException exception =
            assertThrows(GoviewException.class,
                () -> service.executeRuntime("missing", Map.of(), principal));

        assertThat(exception.getHttpStatus()).isEqualTo(404);
    }

    @Test
    void shouldRejectDisabledDatasetAtRuntime() {
        GoviewDatasetDO dataset = dataset();
        dataset.setStatus(DisEnableStatusEnum.DISABLE);
        when(baseMapper.selectByCode("sales_by_region", TENANT_ID)).thenReturn(dataset);

        GoviewException exception =
            assertThrows(GoviewException.class,
                () -> service.executeRuntime("sales_by_region", Map.of(), principal));

        assertThat(exception.getHttpStatus()).isEqualTo(403);
        assertThat(exception.getMessage()).isEqualTo("数据集已停用");
    }

    @Test
    void shouldRejectDisabledDataSourceAtRuntime() {
        when(baseMapper.selectByCode("sales_by_region", TENANT_ID)).thenReturn(dataset());
        GoviewDataSourceDO dataSource = dataSource();
        dataSource.setStatus(DisEnableStatusEnum.DISABLE);
        when(dataSourceMapper.selectByIdAndTenant(DATA_SOURCE_ID, TENANT_ID))
            .thenReturn(dataSource);

        GoviewException exception =
            assertThrows(GoviewException.class,
                () -> service.executeRuntime("sales_by_region", Map.of(), principal));

        assertThat(exception.getHttpStatus()).isEqualTo(403);
        assertThat(exception.getMessage()).isEqualTo("数据源已停用");
    }

    @Test
    void shouldReturnRowsAtRuntime() {
        when(baseMapper.selectByCode("sales_by_region", TENANT_ID)).thenReturn(dataset());
        when(dataSourceMapper.selectByIdAndTenant(DATA_SOURCE_ID, TENANT_ID))
            .thenReturn(dataSource());
        GoviewDatasetPreviewResp preview = GoviewDatasetPreviewResp.builder()
            .columns(List.of())
            .rows(List.of(Map.of("region", "华东")))
            .truncated(false)
            .build();
        when(executor.execute(any(), any(), any())).thenReturn(preview);

        List<Map<String, Object>> rows =
            service.executeRuntime("sales_by_region", Map.of("year", 2026), principal);

        assertThat(rows).containsExactly(Map.of("region", "华东"));
    }

    @Test
    void shouldWrapExecutionFailureAsServerError() {
        when(baseMapper.selectByCode("sales_by_region", TENANT_ID)).thenReturn(dataset());
        when(dataSourceMapper.selectByIdAndTenant(DATA_SOURCE_ID, TENANT_ID))
            .thenReturn(dataSource());
        when(executor.execute(any(), any(), any()))
            .thenThrow(GoviewException.business("查询超时"));

        GoviewException exception =
            assertThrows(GoviewException.class,
                () -> service.executeRuntime("sales_by_region", Map.of(), principal));

        assertThat(exception.getHttpStatus()).isEqualTo(500);
        assertThat(exception.getMessage()).isEqualTo("查询超时");
    }

    @Test
    void shouldHideDataSourceConfigErrorAtRuntime() {
        when(baseMapper.selectByCode("sales_by_region", TENANT_ID)).thenReturn(dataset());
        when(dataSourceMapper.selectByIdAndTenant(DATA_SOURCE_ID, TENANT_ID))
            .thenReturn(dataSource());
        when(executor.execute(any(), any(), any()))
            .thenThrow(new GoviewDataSourceConfigException("数据库地址 10.0.0.1 不在允许的网段内"));

        GoviewException exception =
            assertThrows(GoviewException.class,
                () -> service.executeRuntime("sales_by_region", Map.of(), principal));

        assertThat(exception.getHttpStatus()).isEqualTo(500);
        assertThat(exception.getMessage()).isEqualTo("数据集执行失败，请联系管理员");
    }

    private GoviewDatasetReq createRequest() {
        GoviewDatasetReq req = new GoviewDatasetReq();
        req.setDatasourceId(DATA_SOURCE_ID);
        req.setCode("sales_by_region");
        req.setName("按区域统计销售");
        req.setSqlText("SELECT region, SUM(amount) AS amount FROM sales "
            + "WHERE year = :year GROUP BY region");
        req.setParams(List.of(param("year", true)));
        req.setMaxRows(10);
        req.setCacheSeconds(0);
        req.setStatus(DisEnableStatusEnum.ENABLE);
        return req;
    }

    private GoviewDatasetUpdateReq updateRequest(Long categoryId) {
        GoviewDatasetUpdateReq req = new GoviewDatasetUpdateReq();
        req.setId(DATASET_ID);
        req.setDatasourceId(DATA_SOURCE_ID);
        req.setCode("sales_by_region");
        req.setName("按区域统计销售");
        req.setSqlText("SELECT region, SUM(amount) AS amount FROM sales "
            + "WHERE year = :year GROUP BY region");
        req.setParams(List.of(param("year", true)));
        req.setMaxRows(10);
        req.setCacheSeconds(0);
        req.setStatus(DisEnableStatusEnum.ENABLE);
        req.setCategoryId(categoryId);
        return req;
    }

    private GoviewDatasetParamReq param(String name, boolean required) {
        GoviewDatasetParamReq param = new GoviewDatasetParamReq();
        param.setName(name);
        param.setType("number");
        param.setRequired(required);
        return param;
    }

    private GoviewDatasetDO dataset() {
        GoviewDatasetDO dataset = new GoviewDatasetDO();
        dataset.setId(DATASET_ID);
        dataset.setTenantId(TENANT_ID);
        dataset.setDatasourceId(DATA_SOURCE_ID);
        dataset.setCode("sales_by_region");
        dataset.setName("按区域统计销售");
        dataset.setSqlText("SELECT region FROM sales WHERE year = :year");
        dataset.setParamsJson("[{\"name\":\"year\",\"type\":\"number\",\"required\":true}]");
        dataset.setMaxRows(10);
        dataset.setCacheSeconds(0);
        dataset.setStatus(DisEnableStatusEnum.ENABLE);
        return dataset;
    }

    private GoviewDataSourceDO dataSource() {
        GoviewDataSourceDO dataSource = new GoviewDataSourceDO();
        dataSource.setId(DATA_SOURCE_ID);
        dataSource.setTenantId(TENANT_ID);
        dataSource.setName("销售库");
        dataSource.setCode("sales");
        dataSource.setDbType(GoviewDataSourceTypeEnum.MYSQL);
        dataSource.setJdbcUrl("jdbc:mysql://127.0.0.1:3306/sales");
        dataSource.setUsername("reader");
        dataSource.setPassword("pwd");
        dataSource.setPoolSize(2);
        dataSource.setQueryTimeout(5);
        dataSource.setStatus(DisEnableStatusEnum.ENABLE);
        return dataSource;
    }
}

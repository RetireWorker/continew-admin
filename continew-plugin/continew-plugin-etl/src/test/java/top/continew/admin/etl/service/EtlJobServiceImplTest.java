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

package top.continew.admin.etl.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;
import top.continew.admin.etl.client.SeaTunnelEngineClient;
import top.continew.admin.etl.config.EtlPluginProperties;
import top.continew.admin.etl.enums.EtlDbTypeEnum;
import top.continew.admin.etl.enums.EtlInstanceStatusEnum;
import top.continew.admin.etl.enums.EtlJobStatusEnum;
import top.continew.admin.etl.enums.EtlTriggerTypeEnum;
import top.continew.admin.etl.mapper.EtlDataSourceMapper;
import top.continew.admin.etl.mapper.EtlJobCategoryMapper;
import top.continew.admin.etl.mapper.EtlJobInstanceMapper;
import top.continew.admin.etl.mapper.EtlJobMapper;
import top.continew.admin.etl.mapper.EtlJobVersionMapper;
import top.continew.admin.etl.model.entity.EtlDataSourceDO;
import top.continew.admin.etl.model.entity.EtlJobDO;
import top.continew.admin.etl.model.entity.EtlJobInstanceDO;
import top.continew.admin.etl.model.entity.EtlJobVersionDO;
import top.continew.admin.etl.model.req.EtlJobPublishReq;
import top.continew.admin.etl.model.resp.EtlJobInstanceResp;
import top.continew.admin.etl.service.impl.EtlJobServiceImpl;
import top.continew.admin.etl.util.EtlSecretUtils;
import top.continew.starter.core.exception.BadRequestException;

import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

/**
 * ETL 任务触发单元测试
 *
 * <p>
 * 覆盖并发去重、状态机入口（PENDING_SUBMIT/SUBMITTING/RUNNING/FAILED）与提交结果判定。
 * </p>
 *
 * @author wyf
 * @since 5.0.0
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class EtlJobServiceImplTest {

    @Mock
    private EtlJobVersionMapper jobVersionMapper;

    @Mock
    private EtlJobInstanceMapper jobInstanceMapper;

    @Mock
    private EtlDataSourceMapper dataSourceMapper;

    @Mock
    private EtlJobCategoryMapper categoryMapper;

    @Mock
    private SeaTunnelConfigRenderService renderService;

    @Mock
    private DagConfigRenderService dagRenderService;

    @Mock
    private SeaTunnelEngineClient seaTunnelClient;

    @Mock
    private EtlScheduleBridgeService scheduleBridgeService;

    @Mock
    private EtlAlertService alertService;

    @Mock
    private TransactionTemplate transactionTemplate;

    @Mock
    private EtlJobMapper jobMapper;

    private EtlPluginProperties properties;
    private EtlJobServiceImpl jobService;

    /**
     * 预热 MyBatis-Plus 实体的 lambda 列缓存
     */
    @BeforeAll
    static void initTableInfo() {
        MybatisConfiguration configuration = new MybatisConfiguration();
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(configuration, "");
        assistant.setCurrentNamespace("top.continew.admin.etl");
        TableInfoHelper.initTableInfo(assistant, EtlJobInstanceDO.class);
    }

    @BeforeEach
    void setUp() {
        properties = new EtlPluginProperties();
        jobService = new EtlJobServiceImpl(jobVersionMapper, jobInstanceMapper, dataSourceMapper,
            categoryMapper, renderService, dagRenderService, seaTunnelClient, scheduleBridgeService,
            properties, alertService, transactionTemplate);
        ReflectionTestUtils.setField(jobService, "baseMapper", jobMapper);
        // 事务模板在单测中直接执行回调，不依赖真实数据源
        doAnswer(invocation -> {
            TransactionCallback<?> callback = invocation.getArgument(0);
            return callback.doInTransaction(mock(TransactionStatus.class));
        }).when(transactionTemplate).execute(any());
    }

    @Test
    @DisplayName("提交成功时实例先落 PENDING_SUBMIT，再进入 RUNNING")
    void shouldCreateInstanceAndRunWhenSubmitSucceeds() {
        EtlJobDO job = publishedJob();
        when(jobMapper.selectById(1L)).thenReturn(job);
        when(jobMapper.lockById(1L)).thenReturn(1L);
        when(jobInstanceMapper.selectCount(any())).thenReturn(0L);
        when(seaTunnelClient.checkEngineHealth()).thenReturn(Map.of("reachable", true));
        when(seaTunnelClient.submitJob(any())).thenReturn("engine-1");
        // 实例对象后续会被原地修改，需在插入时记录状态
        AtomicReference<EtlInstanceStatusEnum> insertedStatus = new AtomicReference<>();
        doAnswer(invocation -> {
            insertedStatus.set(((EtlJobInstanceDO) invocation.getArgument(0)).getStatus());
            return 1;
        }).when(jobInstanceMapper).insert(any(EtlJobInstanceDO.class));

        EtlJobInstanceResp resp = jobService.trigger(1L, EtlTriggerTypeEnum.MANUAL);

        verify(jobInstanceMapper).insert(any(EtlJobInstanceDO.class));
        assertEquals(EtlInstanceStatusEnum.PENDING_SUBMIT, insertedStatus.get());
        assertEquals(EtlInstanceStatusEnum.RUNNING, resp.getStatus());
        assertEquals("engine-1", resp.getEngineJobId());
        assertEquals("engine-1", job.getLastEngineJobId());
        verify(alertService, never()).notifyInstanceFinished(any(), any());
    }

    @Test
    @DisplayName("同一任务存在进行中实例时拒绝触发，且不提交引擎")
    void shouldRejectTriggerWhenActiveInstanceExists() {
        EtlJobDO job = publishedJob();
        when(jobMapper.selectById(1L)).thenReturn(job);
        when(jobMapper.lockById(1L)).thenReturn(1L);
        when(jobInstanceMapper.selectCount(any())).thenReturn(1L);
        when(seaTunnelClient.checkEngineHealth()).thenReturn(Map.of("reachable", true));

        BadRequestException exception = assertThrows(BadRequestException.class,
            () -> jobService.trigger(1L, EtlTriggerTypeEnum.MANUAL));

        assertTrue(exception.getMessage().contains("进行中"));
        verify(jobInstanceMapper, never()).insert(any(EtlJobInstanceDO.class));
        verify(seaTunnelClient, never()).submitJob(any());
    }

    @Test
    @DisplayName("引擎未返回 jobId 时实例落 FAILED 并告警，不得置为 RUNNING")
    void shouldFailWhenEngineReturnsNoJobId() {
        EtlJobDO job = publishedJob();
        when(jobMapper.selectById(1L)).thenReturn(job);
        when(jobMapper.lockById(1L)).thenReturn(1L);
        when(jobInstanceMapper.selectCount(any())).thenReturn(0L);
        when(seaTunnelClient.checkEngineHealth()).thenReturn(Map.of("reachable", true));
        when(seaTunnelClient.submitJob(any())).thenReturn(null);

        EtlJobInstanceResp resp = jobService.trigger(1L, EtlTriggerTypeEnum.MANUAL);

        assertEquals(EtlInstanceStatusEnum.FAILED, resp.getStatus());
        assertTrue(resp.getErrorMessage().contains("未返回 jobId"));
        verify(alertService).notifyInstanceFinished(any(), eq(EtlInstanceStatusEnum.FAILED));
    }

    @Test
    @DisplayName("任务未发布时拒绝触发")
    void shouldRejectTriggerWhenJobNotPublished() {
        EtlJobDO job = publishedJob();
        job.setStatus(EtlJobStatusEnum.DRAFT);
        when(jobMapper.selectById(1L)).thenReturn(job);

        assertThrows(BadRequestException.class,
            () -> jobService.trigger(1L, EtlTriggerTypeEnum.MANUAL));
        verify(jobInstanceMapper, never()).insert(any(EtlJobInstanceDO.class));
    }

    @Test
    @DisplayName("DAG 主键不可解析时发布原样抛出可读错误，且不落版本")
    void shouldPropagateReadableErrorWhenDagPrimaryKeyUnresolved() {
        EtlJobDO job = publishedJob();
        job.setEditorMode("DAG");
        job.setDagJson("{\"nodes\":[]}");
        when(jobMapper.selectById(1L)).thenReturn(job);
        String message = "SINK 主键字段 [uid] 不在上游字段映射的输出中，可用字段：NAME";
        when(dagRenderService.render(any(), eq(1L), any(), any(), any()))
            .thenThrow(new BadRequestException(message));

        BadRequestException ex = assertThrows(BadRequestException.class,
            () -> jobService.publish(1L, new EtlJobPublishReq()));

        assertEquals(message, ex.getMessage(), "发布接口应原样拿到可读的主键校验消息");
        verify(jobVersionMapper, never()).insert(any(EtlJobVersionDO.class));
    }

    @Test
    @DisplayName("提交前把密码掩码替换为数据源真实密码")
    void shouldInjectDatasourcePasswordBeforeSubmit() {
        EtlJobDO job = publishedJob();
        job.setSourceDatasourceId(7L);
        job.setPublishedConfigJson("{\"source\":[{\"plugin_name\":\"Jdbc\",\"password\":\""
            + EtlSecretUtils.MASK + "\"}]}");
        when(jobMapper.selectById(1L)).thenReturn(job);
        when(jobMapper.lockById(1L)).thenReturn(1L);
        when(jobInstanceMapper.selectCount(any())).thenReturn(0L);
        when(seaTunnelClient.checkEngineHealth()).thenReturn(Map.of("reachable", true));
        EtlDataSourceDO dataSource = new EtlDataSourceDO();
        dataSource.setId(7L);
        dataSource.setName("source-ds");
        dataSource.setPassword("resolved-password");
        when(dataSourceMapper.selectById(7L)).thenReturn(dataSource);
        when(seaTunnelClient.submitJob(any())).thenReturn("engine-1");

        jobService.trigger(1L, EtlTriggerTypeEnum.MANUAL);

        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(seaTunnelClient).submitJob(captor.capture());
        assertTrue(captor.getValue().contains("resolved-password"));
        assertFalse(captor.getValue().contains(EtlSecretUtils.MASK));
    }

    @Test
    @DisplayName("数据源缺失时注入失败：实例置 FAILED 且不提交引擎")
    void shouldFailWhenDatasourceMissingBeforeSubmit() {
        EtlJobDO job = publishedJob();
        job.setSourceDatasourceId(99L);
        job.setPublishedConfigJson("{\"source\":[{\"password\":\"" + EtlSecretUtils.MASK + "\"}]}");
        when(jobMapper.selectById(1L)).thenReturn(job);
        when(jobMapper.lockById(1L)).thenReturn(1L);
        when(jobInstanceMapper.selectCount(any())).thenReturn(0L);
        when(seaTunnelClient.checkEngineHealth()).thenReturn(Map.of("reachable", true));
        when(dataSourceMapper.selectById(99L)).thenReturn(null);
        AtomicReference<EtlJobInstanceDO> lastInstance = new AtomicReference<>();
        doAnswer(invocation -> {
            lastInstance.set(invocation.getArgument(0));
            return 1;
        }).when(jobInstanceMapper).updateById(any(EtlJobInstanceDO.class));

        assertThrows(BadRequestException.class,
            () -> jobService.trigger(1L, EtlTriggerTypeEnum.MANUAL));

        assertEquals(EtlInstanceStatusEnum.FAILED, lastInstance.get().getStatus());
        verify(seaTunnelClient, never()).submitJob(any());
    }

    @Test
    @DisplayName("达梦目标 schema 取数据源 schema 并按数据字典大写规整，其他库保持空串")
    void shouldResolveSinkSchemaForSinkDatasource() {
        EtlDataSourceDO dameng = new EtlDataSourceDO();
        dameng.setDbType(EtlDbTypeEnum.DAMENG);
        dameng.setSchemaName(" app ");
        dameng.setUsername("SYSDBA");
        assertEquals("APP",
            ReflectionTestUtils.invokeMethod(jobService, "resolveSinkSchema", dameng));

        dameng.setSchemaName("  ");
        assertEquals("SYSDBA",
            ReflectionTestUtils.invokeMethod(jobService, "resolveSinkSchema", dameng));

        EtlDataSourceDO mysql = new EtlDataSourceDO();
        mysql.setDbType(EtlDbTypeEnum.MYSQL);
        mysql.setSchemaName("app");
        assertEquals("", ReflectionTestUtils.invokeMethod(jobService, "resolveSinkSchema", mysql));
    }

    /**
     * 构造已发布任务
     *
     * @return 任务实体
     */
    private EtlJobDO publishedJob() {
        EtlJobDO job = new EtlJobDO();
        job.setId(1L);
        job.setStatus(EtlJobStatusEnum.PUBLISHED);
        job.setPublishedConfigJson("{}");
        return job;
    }
}

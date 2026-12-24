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

package top.continew.admin.etl.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;
import top.continew.admin.common.base.service.BaseServiceImpl;
import top.continew.admin.etl.client.SeaTunnelEngineClient;
import top.continew.admin.etl.config.EtlPluginProperties;
import top.continew.admin.etl.enums.EtlDbTypeEnum;
import top.continew.admin.etl.enums.EtlInstanceStatusEnum;
import top.continew.admin.etl.enums.EtlJobStatusEnum;
import top.continew.admin.etl.enums.EtlScheduleStatusEnum;
import top.continew.admin.etl.enums.EtlSyncModeEnum;
import top.continew.admin.etl.enums.EtlTriggerTypeEnum;
import top.continew.admin.etl.mapper.EtlDataSourceMapper;
import top.continew.admin.etl.mapper.EtlJobCategoryMapper;
import top.continew.admin.etl.mapper.EtlJobInstanceMapper;
import top.continew.admin.etl.mapper.EtlJobMapper;
import top.continew.admin.etl.mapper.EtlJobVersionMapper;
import top.continew.admin.etl.model.entity.EtlDataSourceDO;
import top.continew.admin.etl.model.entity.EtlJobCategoryDO;
import top.continew.admin.etl.model.entity.EtlJobDO;
import top.continew.admin.etl.model.entity.EtlJobInstanceDO;
import top.continew.admin.etl.model.entity.EtlJobVersionDO;
import top.continew.admin.etl.model.query.EtlJobQuery;
import top.continew.admin.etl.model.req.EtlJobPublishReq;
import top.continew.admin.etl.model.req.EtlJobReq;
import top.continew.admin.etl.model.req.EtlJobScheduleReq;
import top.continew.admin.etl.model.resp.EtlJobInstanceResp;
import top.continew.admin.etl.model.resp.EtlJobResp;
import top.continew.admin.etl.service.DagConfigRenderService;
import top.continew.admin.etl.service.EtlAlertService;
import top.continew.admin.etl.service.EtlJobService;
import top.continew.admin.etl.service.EtlScheduleBridgeService;
import top.continew.admin.etl.service.SeaTunnelConfigRenderService;
import top.continew.admin.etl.util.EtlConnectorUtils;
import top.continew.admin.etl.util.EtlSecretUtils;
import top.continew.starter.core.exception.BadRequestException;
import top.continew.starter.extension.crud.model.query.SortQuery;
import top.continew.starter.extension.tenant.context.TenantContextHolder;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * ETL 任务业务实现
 *
 * <p>
 * 负责任务的发布、触发、调度启停与版本管理。提交执行时通过 SeaTunnelEngineClient 对接引擎，
 * 定时调度通过 EtlScheduleBridgeService 复用 continew-plugin-schedule。
 * </p>
 *
 * @author wyf
 * @since 5.0.0
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class EtlJobServiceImpl
    extends BaseServiceImpl<EtlJobMapper, EtlJobDO, EtlJobResp, EtlJobResp, EtlJobQuery, EtlJobReq>
    implements EtlJobService {

    private final EtlJobVersionMapper jobVersionMapper;
    private final EtlJobInstanceMapper jobInstanceMapper;
    private final EtlDataSourceMapper dataSourceMapper;
    private final EtlJobCategoryMapper categoryMapper;
    private final SeaTunnelConfigRenderService renderService;
    private final DagConfigRenderService dagRenderService;
    private final SeaTunnelEngineClient seaTunnelClient;
    private final EtlScheduleBridgeService scheduleBridgeService;
    private final EtlPluginProperties properties;
    private final EtlAlertService alertService;
    private final TransactionTemplate transactionTemplate;

    /**
     * 实例「进行中」状态集合
     * <p>
     * 处于这些状态的实例表示作业尚未结束（提交中/运行中/停止中），
     * 此时删除任务会导致实例失去归属、无法停止与追溯，因此需要拦截删除。
     * </p>
     */
    private static final List<EtlInstanceStatusEnum> IN_FLIGHT_INSTANCE_STATUSES = List.of(
        EtlInstanceStatusEnum.PENDING_SUBMIT, EtlInstanceStatusEnum.SUBMITTING,
        EtlInstanceStatusEnum.RUNNING, EtlInstanceStatusEnum.STOPPING);

    @Override
    protected void fill(Object resp) {
        if (resp instanceof EtlJobResp jobResp) {
            // 返回前端前统一脱敏：兼容历史版本中已落库的明文配置，掩码重复脱敏结果不变
            jobResp.setPublishedConfigJson(EtlSecretUtils.mask(jobResp.getPublishedConfigJson()));
            if (jobResp.getCategoryId() != null) {
                EtlJobCategoryDO category = categoryMapper.selectById(jobResp.getCategoryId());
                if (category != null) {
                    jobResp.setCategoryName(category.getName());
                }
            }
        }
    }

    @Override
    public void beforeCreate(EtlJobReq req) {
        normalizeJsonFields(req);
        checkJobCodeDuplicate(req.getJobCode(), null);
    }

    @Override
    public void beforeUpdate(EtlJobReq req, Long id) {
        normalizeJsonFields(req);
        checkJobCodeDuplicate(req.getJobCode(), id);
    }

    /**
     * 删除前置处理：拦截运行中任务，并级联删除关联的 SnailJob 调度任务
     *
     * <p>
     * 存在未进入终态的实例（待提交/提交中/运行中/停止中）时禁止删除任务，避免任务被删除后
     * 实例失去归属、无法停止与追溯；确认无运行实例后，同步删除 SnailJob 中对应的调度任务，
     * 否则调度任务会成为孤儿，定时触发时找不到对应 ETL 任务。
     * 调度插件未启用或调度任务已不存在时忽略异常，确保 ETL 任务能正常删除。
     * </p>
     *
     * @param ids 任务 ID 列表
     */
    @Override
    public void beforeDelete(List<Long> ids) {
        for (Long id : ids) {
            EtlJobDO job = baseMapper.selectById(id);
            if (job == null) {
                continue;
            }
            // 运行中实例保护：存在处于非终态实例的任务不允许删除
            Long runningCount =
                jobInstanceMapper.selectCount(new LambdaQueryWrapper<EtlJobInstanceDO>()
                    .eq(EtlJobInstanceDO::getJobId, id)
                    .in(EtlJobInstanceDO::getStatus, IN_FLIGHT_INSTANCE_STATUSES));
            if (runningCount != null && runningCount > 0) {
                throw new BadRequestException("任务 [" + job.getJobName() + "] 存在 " + runningCount
                    + " 个未结束的执行实例，请先停止实例后再删除任务");
            }
            if (job.getScheduleJobId() == null) {
                continue;
            }
            try {
                scheduleBridgeService.delete(job.getScheduleJobId());
            } catch (Exception e) {
                // 调度插件未启用或调度任务已不存在，忽略异常，确保 ETL 任务能正常删除
                log.warn("删除任务 [{}] 的调度任务 [{}] 失败：{}", id, job.getScheduleJobId(), e.getMessage());
            }
        }
    }

    /**
     * 检查任务编码是否重复
     *
     * @param jobCode   任务编码
     * @param excludeId 排除的任务 ID（更新时排除自身）
     */
    private void checkJobCodeDuplicate(String jobCode, Long excludeId) {
        if (StrUtil.isBlank(jobCode)) {
            return;
        }
        com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<EtlJobDO> qw =
            new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<>();
        qw.eq(EtlJobDO::getJobCode, jobCode);
        if (excludeId != null) {
            qw.ne(EtlJobDO::getId, excludeId);
        }
        long count = baseMapper.selectCount(qw);
        if (count > 0) {
            throw new BadRequestException("任务编码 '" + jobCode + "' 已存在，请更换编码");
        }
    }

    /**
     * 规范化请求中的 JSON 字段，避免空字符串写入数据库 JSON 类型列报错
     *
     * <p>
     * MySQL 的 JSON 类型列不接受空字符串（"Invalid JSON text: The document is empty."）， 此处将所有 JSON
     * 字段的空字符串统一转为 null，保证写入安全。同时清理首尾空白。
     * </p>
     *
     * @param req 任务请求对象
     */
    private void normalizeJsonFields(EtlJobReq req) {
        req.setTransformConfigJson(StrUtil.isBlank(req.getTransformConfigJson())
            ? null
            : req.getTransformConfigJson().trim());
        req.setFieldMappingJson(
            StrUtil.isBlank(req.getFieldMappingJson()) ? null : req.getFieldMappingJson().trim());
        req.setIncrementalConfigJson(StrUtil.isBlank(req.getIncrementalConfigJson())
            ? null
            : req.getIncrementalConfigJson().trim());
        req.setMultiTableMappingJson(StrUtil.isBlank(req.getMultiTableMappingJson())
            ? null
            : req.getMultiTableMappingJson().trim());
        req.setSourceConnectorConfigJson(StrUtil.isBlank(req.getSourceConnectorConfigJson())
            ? null
            : req.getSourceConnectorConfigJson().trim());
        req.setSinkConnectorConfigJson(StrUtil.isBlank(req.getSinkConnectorConfigJson())
            ? null
            : req.getSinkConnectorConfigJson().trim());
        req.setDagJson(StrUtil.isBlank(req.getDagJson()) ? null : req.getDagJson().trim());
        // editorMode 为空时默认 WIZARD
        if (req.getEditorMode() == null || req.getEditorMode().isBlank()) {
            req.setEditorMode("WIZARD");
        }
        // jobConfigJson：向导模式 trim，DAG 模式允许为空
        if (req.getJobConfigJson() != null) {
            req.setJobConfigJson(req.getJobConfigJson().trim());
        }
        // 校验：向导模式必须填 jobConfigJson + 连接器/数据源；DAG 模式必须填 dagJson
        if ("DAG".equalsIgnoreCase(req.getEditorMode())) {
            if (req.getDagJson() == null) {
                throw new BadRequestException("DAG 模式下画布配置不能为空");
            }
            // DAG 模式下连接器类型和数据源在画布节点上配置，全局字段补默认值避免 NOT NULL 约束报错
            if (StrUtil.isBlank(req.getSourceType())) {
                req.setSourceType("DAG");
            }
            if (StrUtil.isBlank(req.getSinkType())) {
                req.setSinkType("DAG");
            }
            if (req.getSourceDatasourceId() == null) {
                req.setSourceDatasourceId(0L);
            }
            if (req.getSinkDatasourceId() == null) {
                req.setSinkDatasourceId(0L);
            }
        } else {
            if (StrUtil.isBlank(req.getJobConfigJson())) {
                throw new BadRequestException("任务配置不能为空");
            }
            // 向导模式下连接器类型必填；数据源仅对「需要绑定数据源」的连接器必填
            // （File/Http/Console 等连接器无数据源概念，连接信息写在连接器参数中）
            if (StrUtil.isBlank(req.getSourceType())) {
                throw new BadRequestException("源连接器类型不能为空");
            }
            if (StrUtil.isBlank(req.getSinkType())) {
                throw new BadRequestException("目标连接器类型不能为空");
            }
            if (EtlConnectorUtils.needsDatasource(req.getSourceType())
                && req.getSourceDatasourceId() == null) {
                throw new BadRequestException("源连接器 [" + req.getSourceType() + "] 需要选择源数据源");
            }
            if (EtlConnectorUtils.needsDatasource(req.getSinkType())
                && req.getSinkDatasourceId() == null) {
                throw new BadRequestException("目标连接器 [" + req.getSinkType() + "] 需要选择目标数据源");
            }
            // 无需数据源的连接器补 0，满足数据库 NOT NULL 约束（与 DAG 模式保持一致）
            if (req.getSourceDatasourceId() == null) {
                req.setSourceDatasourceId(0L);
            }
            if (req.getSinkDatasourceId() == null) {
                req.setSinkDatasourceId(0L);
            }
        }
    }

    /**
     * 自定义排序：未指定排序条件时默认按创建时间倒序
     *
     * <p>
     * 任务列表默认展示最新创建的任务在前，便于用户快速定位。若前端显式传入排序条件， 则优先使用前端的排序条件。
     * </p>
     *
     * @param queryWrapper 查询条件构造器
     * @param sortQuery    排序条件
     */
    @Override
    protected void sort(QueryWrapper<EtlJobDO> queryWrapper, SortQuery sortQuery) {
        if (sortQuery == null || sortQuery.getSort().isUnsorted()) {
            queryWrapper.orderByDesc("create_time");
            return;
        }
        super.sort(queryWrapper, sortQuery);
    }

    @Override
    public EtlJobResp publish(Long id, EtlJobPublishReq req) {
        EtlJobDO job = baseMapper.selectById(id);
        if (job == null) {
            throw new BadRequestException("任务不存在");
        }
        if (EtlJobStatusEnum.DISABLED == job.getStatus()) {
            throw new BadRequestException("已停用的任务不允许发布");
        }
        // 版本号自增：取任务当前版本号与版本表最大版本号中的较大者 +1
        // 避免回退到旧版本后再次发布时版本号与已有版本记录碰撞
        int nextVersion =
            Math.max(job.getVersionNo() == null ? 0 : job.getVersionNo(), latestVersionNo(job
                .getId())) + 1;
        // 查出源数据源和目标数据源，构建占位符映射
        EtlDataSourceDO sourceDs = job.getSourceDatasourceId() != null
            ? dataSourceMapper.selectById(job.getSourceDatasourceId())
            : null;
        EtlDataSourceDO sinkDs = job.getSinkDatasourceId() != null
            ? dataSourceMapper.selectById(job.getSinkDatasourceId())
            : null;
        Map<String, String> placeholders = buildPlaceholders(sourceDs, sinkDs, job);
        // 渲染配置：按编辑器模式分流
        // - WIZARD 模式：走现有渲染管线（jobConfigJson -> 增量/映射/转换注入 -> 占位符替换）
        // - DAG 模式：走 DAG 渲染器（dagJson -> 拓扑排序 -> source/transform/sink 生成 -> 数据源注入）
        String renderedConfig;
        if ("DAG".equalsIgnoreCase(job.getEditorMode()) && job.getDagJson() != null
            && !job.getDagJson().isBlank()) {
            // DAG 模式渲染
            renderedConfig = dagRenderService.render(job.getJobCode(), job.getId(), nextVersion, job
                .getDagJson(), placeholders);
        } else {
            // 向导模式渲染（含占位符替换、增量配置注入、字段映射注入、转换配置注入、全量同步 truncate 选项、插入更新 upsert 选项、多表展开）
            renderedConfig = renderService.render(job.getJobCode(), job.getId(), nextVersion, job
                .getJobConfigJson(), job.getIncrementalConfigJson(), job.getFieldMappingJson(),
                job
                    .getTransformConfigJson(),
                job.getSyncMode(), job.getSourceTable(), job.getSourceSql(), job
                    .getSinkTable(),
                job.getIncrementalColumn(), job.getIncrementalMode(), job
                    .getIncrementalStartValue(),
                job.getLastIncrementalValue(), job
                    .getIncrementalWindowSeconds(),
                placeholders, job.getMultiTableMappingJson(), job
                    .getSinkPrimaryKeys(),
                job.getWriteMode(), job.getSourceType());
            // 合并连接器额外参数到 source/sink 节点
            renderedConfig =
                mergeConnectorExtraParams(renderedConfig, job.getSourceConnectorConfigJson(), job
                    .getSinkConnectorConfigJson(), job.getSyncMode(), job.getSourceType());
        }
        // 渲染结果校验：存在未替换的占位符说明连接信息缺失，直接拦截并列出缺失项
        renderService.validateNoUnresolvedPlaceholders(renderedConfig, job.getJobName());
        // 持久化前脱敏：先登记数据源引用（提交时据此注入真实密码），再把密码字段替换为掩码，
        // 保证 published_config_json / rendered_config_json 中不出现明文密码
        String persistedConfig = EtlSecretUtils.bindDatasourceRefs(renderedConfig, job
            .getSourceDatasourceId(), job.getSinkDatasourceId());
        persistedConfig = EtlSecretUtils.mask(persistedConfig);
        // 创建版本快照
        EtlJobVersionDO version = new EtlJobVersionDO();
        version.setJobId(job.getId());
        version.setVersionNo(nextVersion);
        version.setConfigSnapshotJson(EtlSecretUtils.mask(job.getJobConfigJson()));
        version.setRenderedConfigJson(persistedConfig);
        version.setPublishNote(req.getPublishNote());
        version.setPublishedBy(getUserId());
        version.setPublishedTime(LocalDateTime.now());
        jobVersionMapper.insert(version);
        // 更新任务
        job.setPublishedConfigJson(persistedConfig);
        job.setVersionNo(nextVersion);
        job.setStatus(EtlJobStatusEnum.PUBLISHED);
        baseMapper.updateById(job);
        return BeanUtil.toBean(job, EtlJobResp.class);
    }

    @Override
    public EtlJobInstanceResp trigger(Long id, EtlTriggerTypeEnum triggerType) {
        return trigger(id, triggerType, 0);
    }

    @Override
    public EtlJobInstanceResp trigger(Long id, EtlTriggerTypeEnum triggerType,
        Integer runtimeRetryCount) {
        EtlJobDO job = baseMapper.selectById(id);
        if (job == null) {
            throw new BadRequestException("任务不存在");
        }
        if (EtlJobStatusEnum.PUBLISHED != job.getStatus()) {
            throw new BadRequestException("仅已发布状态的任务允许执行");
        }
        // 前置检查：SeaTunnel 引擎连通性
        Map<String, Object> healthResult = seaTunnelClient.checkEngineHealth();
        Boolean reachable = (Boolean) healthResult.get("reachable");
        if (reachable != null && !reachable) {
            throw new BadRequestException((String) healthResult.get("message"));
        }
        // 并发去重 + 创建实例：短事务内锁定任务行后检查进行中实例并插入，
        // 引擎提交在事务外执行，避免长时间持有数据库锁
        EtlJobInstanceDO instance = claimInstance(job, triggerType, runtimeRetryCount);
        instance.setStatus(EtlInstanceStatusEnum.SUBMITTING);
        jobInstanceMapper.updateById(instance);
        // 提交前注入真实密码：持久化配置只含掩码，从 etl_datasource 解密读取后替换；
        // 数据源缺失或密码为空时直接失败，绝不把含掩码的半成品配置提交给引擎
        String submitConfig;
        try {
            submitConfig = EtlSecretUtils.injectPasswords(job.getPublishedConfigJson(), job
                .getSourceDatasourceId(), job.getSinkDatasourceId(),
                this::resolveDatasourcePassword);
        } catch (RuntimeException e) {
            instance.setStatus(EtlInstanceStatusEnum.FAILED);
            instance.setErrorMessage(StrUtil.sub(e.getMessage(), 0, 500));
            instance.setEndTime(LocalDateTime.now());
            jobInstanceMapper.updateById(instance);
            alertService.notifyInstanceFinished(instance, EtlInstanceStatusEnum.FAILED);
            throw e instanceof BadRequestException ? e : new BadRequestException(e.getMessage());
        }
        // 提交到引擎（失败自动重试，最多 maxRetry 次）
        int maxRetry = properties.getEngine().getMaxRetry();
        String engineJobId = null;
        Exception lastException = null;
        int actualRetryCount = 0;
        for (int attempt = 0; attempt <= maxRetry; attempt++) {
            try {
                engineJobId = seaTunnelClient.submitJob(submitConfig);
                lastException = null;
                break;
            } catch (Exception e) {
                lastException = e;
                if (attempt < maxRetry) {
                    actualRetryCount++;
                    try {
                        Thread.sleep(1000);
                    } catch (InterruptedException ignored) {
                        Thread.currentThread().interrupt();
                    }
                }
            }
        }
        instance.setRetryCount(actualRetryCount);
        // 提交失败有两种表现：调用抛异常，或引擎返回体中没有 jobId。
        // 后者必须视为失败，否则实例会以空 engineJobId 永远停留在 RUNNING。
        boolean submitFailed = lastException != null || StrUtil.isBlank(engineJobId);
        if (submitFailed) {
            instance.setStatus(EtlInstanceStatusEnum.FAILED);
            String errorMessage = lastException != null
                ? lastException.getMessage()
                : "SeaTunnel 引擎未返回 jobId，提交失败";
            instance.setErrorMessage(StrUtil.sub(errorMessage, 0, 500));
            instance.setEndTime(LocalDateTime.now());
        } else {
            instance.setEngineJobId(engineJobId);
            instance.setStatus(EtlInstanceStatusEnum.RUNNING);
        }
        jobInstanceMapper.updateById(instance);
        // 更新任务最近引擎任务 ID（提交失败时保留上一次成功提交的值）
        if (StrUtil.isNotBlank(instance.getEngineJobId())) {
            job.setLastEngineJobId(instance.getEngineJobId());
            baseMapper.updateById(job);
        }
        // 提交阶段失败：提交重试（engine.maxRetry）已耗尽，直接发送失败告警。
        // 运行期自动重跑仅覆盖「提交成功后在引擎内失败」的场景，避免此处与重跑互相叠加。
        if (submitFailed) {
            alertService.notifyInstanceFinished(instance, EtlInstanceStatusEnum.FAILED);
        }
        return BeanUtil.toBean(instance, EtlJobInstanceResp.class);
    }

    /**
     * 在数据库事务内认领一次执行
     * <p>
     * 先对 etl_job 行加排他锁，再检查同一任务是否已有进行中实例并插入 PENDING_SUBMIT 实例。
     * 行锁让手工触发、定时调度、重跑三个入口串行化，后到者能读到先到者已提交的实例并拒绝，
     * 避免「检查-插入」之间的竞态导致同一任务并行提交多个引擎作业。
     * </p>
     *
     * @param job               任务
     * @param triggerType       触发方式
     * @param runtimeRetryCount 运行期已自动重跑次数
     * @return 已插入的实例
     */
    private EtlJobInstanceDO claimInstance(EtlJobDO job, EtlTriggerTypeEnum triggerType,
        Integer runtimeRetryCount) {
        boolean ignoreTenant = TenantContextHolder.isIgnore();
        // 实例统一归属租户 0，去重检查需忽略租户条件，避免不同租户上下文漏检已有实例
        TenantContextHolder.setIgnore(true);
        try {
            return transactionTemplate.execute(status -> {
                if (baseMapper.lockById(job.getId()) == null) {
                    throw new BadRequestException("任务不存在");
                }
                Long activeCount = jobInstanceMapper.selectCount(Wrappers
                    .lambdaQuery(EtlJobInstanceDO.class)
                    .eq(EtlJobInstanceDO::getJobId, job.getId())
                    .in(EtlJobInstanceDO::getStatus, IN_FLIGHT_INSTANCE_STATUSES));
                if (activeCount != null && activeCount > 0) {
                    throw new BadRequestException("任务已有进行中的实例（提交中/运行中/停止中），请待其结束后再执行");
                }
                EtlJobInstanceDO instance = new EtlJobInstanceDO();
                instance.setJobId(job.getId());
                instance.setJobVersionId(latestVersionId(job.getId()));
                instance.setTriggerType(triggerType);
                instance.setStatus(EtlInstanceStatusEnum.PENDING_SUBMIT);
                instance.setStartTime(LocalDateTime.now());
                instance.setRuntimeRetryCount(runtimeRetryCount == null ? 0 : runtimeRetryCount);
                // 定时调度线程无用户上下文，设置默认系统用户
                Long userId = getUserId();
                instance.setCreateUser(userId != null ? userId : 1L);
                instance.setTenantId(0L);
                jobInstanceMapper.insert(instance);
                return instance;
            });
        } finally {
            TenantContextHolder.setIgnore(ignoreTenant);
        }
    }

    @Override
    public EtlJobResp enableSchedule(Long id, EtlJobScheduleReq req) {
        // 校验 Cron 表达式格式（SnailJob 使用 Quartz 风格：秒 分 时 日 月 周 [年]，至少 6 段）
        String cron = req.getCron();
        if (cron != null && cron.trim().split("\\s+").length < 6) {
            throw new BadRequestException("Cron 表达式格式错误，需使用 Quartz 风格（秒 分 时 日 月 周），如：0 * * * * ?");
        }
        EtlJobDO job = baseMapper.selectById(id);
        if (job == null) {
            throw new BadRequestException("任务不存在");
        }
        if (EtlJobStatusEnum.PUBLISHED != job.getStatus()) {
            throw new BadRequestException("仅已发布状态的任务允许启用调度");
        }
        Long scheduleJobId = scheduleBridgeService.createOrUpdate(job, req);
        job.setScheduleJobId(scheduleJobId);
        job.setScheduleStatus(EtlScheduleStatusEnum.ENABLED);
        job.setScheduleCron(req.getCron());
        baseMapper.updateById(job);
        return BeanUtil.toBean(job, EtlJobResp.class);
    }

    @Override
    public EtlJobResp disableSchedule(Long id) {
        EtlJobDO job = baseMapper.selectById(id);
        if (job == null) {
            throw new BadRequestException("任务不存在");
        }
        // 只禁用调度任务，不删除（SnailJob 不允许删除启用状态的任务）
        scheduleBridgeService.disable(job.getScheduleJobId());
        job.setScheduleStatus(EtlScheduleStatusEnum.DISABLED);
        job.setScheduleCron(null);
        baseMapper.updateById(job);
        return BeanUtil.toBean(job, EtlJobResp.class);
    }

    @Override
    public List<Map<String, Object>> listVersions(Long id) {
        List<EtlJobVersionDO> versions =
            jobVersionMapper.selectList(com.baomidou.mybatisplus.core.toolkit.Wrappers
                .lambdaQuery(EtlJobVersionDO.class)
                .eq(EtlJobVersionDO::getJobId, id)
                .orderByDesc(EtlJobVersionDO::getVersionNo));
        return versions.stream().map(v -> {
            Map<String, Object> map = new HashMap<>();
            map.put("id", v.getId());
            map.put("versionNo", v.getVersionNo());
            map.put("publishNote", v.getPublishNote());
            map.put("publishedTime", v.getPublishedTime());
            return map;
        }).toList();
    }

    @Override
    public EtlJobResp disable(Long id) {
        EtlJobDO job = baseMapper.selectById(id);
        if (job == null) {
            throw new BadRequestException("任务不存在");
        }
        if (EtlJobStatusEnum.PUBLISHED != job.getStatus()) {
            throw new BadRequestException("仅已发布状态的任务允许停用");
        }
        job.setStatus(EtlJobStatusEnum.DISABLED);
        baseMapper.updateById(job);
        return BeanUtil.toBean(job, EtlJobResp.class);
    }

    @Override
    public EtlJobResp enable(Long id) {
        EtlJobDO job = baseMapper.selectById(id);
        if (job == null) {
            throw new BadRequestException("任务不存在");
        }
        if (EtlJobStatusEnum.DISABLED != job.getStatus()) {
            throw new BadRequestException("仅已停用状态的任务允许启用");
        }
        job.setStatus(EtlJobStatusEnum.PUBLISHED);
        baseMapper.updateById(job);
        return BeanUtil.toBean(job, EtlJobResp.class);
    }

    @Override
    public Long copyJob(Long id) {
        EtlJobDO source = baseMapper.selectById(id);
        if (source == null) {
            throw new BadRequestException("任务不存在");
        }
        EtlJobDO copy = BeanUtil.toBean(source, EtlJobDO.class);
        copy.setId(null);
        copy.setJobName(source.getJobName() + "_copy");
        copy.setJobCode(source.getJobCode() + "_copy");
        copy.setStatus(EtlJobStatusEnum.DRAFT);
        copy.setVersionNo(0);
        copy.setPublishedConfigJson(null);
        copy.setScheduleJobId(null);
        copy.setLastEngineJobId(null);
        copy.setScheduleStatus(EtlScheduleStatusEnum.UNBOUND);
        baseMapper.insert(copy);
        return copy.getId();
    }

    /**
     * 获取当前登录用户 ID
     *
     * @return 用户 ID
     */
    private Long getUserId() {
        return top.continew.admin.common.context.UserContextHolder.getUserId();
    }

    /**
     * 解析数据源密码，供提交前注入使用
     *
     * <p>
     * JDBC/CDC 连接器取数据源密码字段（{@code @FieldEncrypt} 由 MyBatis 解密为明文）；
     * Kafka/Elasticsearch/RabbitMQ 等非 JDBC 连接器的密码保存在扩展配置中，回退读取 ext_config_json。
     * 数据源已删除或密码为空时抛出明确异常，阻断提交。
     * </p>
     *
     * @param datasourceId 数据源 ID
     * @return 明文密码
     */
    private String resolveDatasourcePassword(Long datasourceId) {
        EtlDataSourceDO dataSource = dataSourceMapper.selectById(datasourceId);
        if (dataSource == null) {
            throw new BadRequestException("数据源不存在，无法注入凭据：ID " + datasourceId);
        }
        String password = dataSource.getPassword();
        if (StrUtil.isBlank(password)
            && dataSource.getDbType() != null
            && !dataSource.getDbType().isJdbc()) {
            Map<String, Object> ext = EtlConnectorUtils.parseExtConfig(dataSource
                .getExtConfigJson());
            password = EtlConnectorUtils.extValue(ext, "password");
        }
        if (StrUtil.isBlank(password)) {
            throw new BadRequestException("数据源密码为空，无法注入凭据：" + dataSource.getName());
        }
        return password;
    }

    /**
     * 构建占位符映射表
     * <p>
     * 将源数据源和目标数据源的实际连接信息映射为 ${sourceHost}、${sourcePort} 等占位符的替换值。
     * 密码字段虽为 @FieldEncrypt 加密存储，但 MyBatis 查出后会自动解密为明文，可直接用于引擎连接。
     * 驱动类名优先取数据源配置的 driverClassName，为空时根据 dbType 推断默认值。
     *
     * @param sourceDs 源数据源实体（可为空）
     * @param sinkDs   目标数据源实体（可为空）
     * @param job      任务实体（用于取 sourceTable/sinkTable）
     * @return 占位符映射表
     */
    private Map<String, String> buildPlaceholders(EtlDataSourceDO sourceDs, EtlDataSourceDO sinkDs,
        EtlJobDO job) {
        return buildPlaceholders(sourceDs, sinkDs, job.getSourceTable(), job.getSinkTable(), job
            .getSourceType(), job.getSinkType());
    }

    /**
     * 构建占位符映射表（重载，支持表单预览场景）
     *
     * @param sourceDs    源数据源实体（可为空）
     * @param sinkDs      目标数据源实体（可为空）
     * @param sourceTable 源表名（可为空）
     * @param sinkTable   目标表名（可为空）
     * @param sourceType  源连接器类型（用于填充非 JDBC 连接器占位符，可为空）
     * @param sinkType    目标连接器类型（用于填充非 JDBC 连接器占位符，可为空）
     * @return 占位符映射表
     */
    private Map<String, String> buildPlaceholders(EtlDataSourceDO sourceDs,
        EtlDataSourceDO sinkDs,
        String sourceTable,
        String sinkTable,
        String sourceType,
        String sinkType) {
        Map<String, String> placeholders = new HashMap<>();
        if (sourceDs != null) {
            placeholders.put("sourceHost", sourceDs.getHost() != null ? sourceDs.getHost() : "");
            placeholders.put("sourcePort",
                sourceDs.getPort() != null ? String.valueOf(sourceDs.getPort()) : "");
            placeholders.put("sourceDatabase",
                sourceDs.getDatabaseName() != null ? sourceDs.getDatabaseName() : "");
            placeholders.put("sourceUsername",
                sourceDs.getUsername() != null ? sourceDs.getUsername() : "");
            placeholders.put("sourcePassword",
                sourceDs.getPassword() != null ? sourceDs.getPassword() : "");
            placeholders.put("sourceDriver", resolveDriverClassName(sourceDs));
            // CDC 相关占位符
            if (sourceDs.getDbType() != null) {
                placeholders.put("sourceDbType", sourceDs.getDbType().getValue());
                switch (sourceDs.getDbType()) {
                    case ORACLE -> placeholders.put("sourceSchema", sourceDs.getSchemaName() != null
                        ? sourceDs.getSchemaName()
                        : "");
                    case POSTGRESQL -> {
                        placeholders.put("sourceSlotName", "seatunnel_slot");
                        placeholders.put("sourcePublication", "seatunnel_pub");
                    }
                    default -> {
                        // 其他数据库类型暂无 CDC 额外占位符
                    }
                }
            }
        }
        if (sinkDs != null) {
            placeholders.put("sinkHost", sinkDs.getHost() != null ? sinkDs.getHost() : "");
            placeholders.put("sinkPort",
                sinkDs.getPort() != null ? String.valueOf(sinkDs.getPort()) : "");
            placeholders.put("sinkDatabase",
                sinkDs.getDatabaseName() != null ? sinkDs.getDatabaseName() : "");
            placeholders.put("sinkUsername",
                sinkDs.getUsername() != null ? sinkDs.getUsername() : "");
            placeholders.put("sinkPassword",
                sinkDs.getPassword() != null ? sinkDs.getPassword() : "");
            placeholders.put("sinkDriver", resolveDriverClassName(sinkDs));
            // 目标库类型占位符（与 sourceDbType 对称），供渲染层对 Oracle/达梦等库做差异化处理
            if (sinkDs.getDbType() != null) {
                placeholders.put("sinkDbType", sinkDs.getDbType().getValue());
            }
            placeholders.put("sinkSchema", resolveSinkSchema(sinkDs));
        }
        if (sourceTable != null) {
            placeholders.put("sourceTable", sourceTable);
        }
        if (sinkTable != null) {
            placeholders.put("sinkTable", sinkTable);
        }
        // 非 JDBC 连接器占位符：从数据源扩展配置（ext_config_json）填充 kafkaBrokers/sourceFilePath/esHost 等，
        // 避免骨架中的占位符未被替换导致提交引擎后运行时失败
        fillNonJdbcPlaceholders(placeholders, sourceDs, sourceType, true);
        fillNonJdbcPlaceholders(placeholders, sinkDs, sinkType, false);
        return placeholders;
    }

    /**
     * 填充非 JDBC 连接器占位符
     * <p>
     * 依据连接器类型从数据源扩展配置（ext_config_json）中读取连接信息，填充到占位符映射表：
     * <ul>
     * <li>Kafka：kafkaBrokers / kafkaTopic / consumerGroup</li>
     * <li>Elasticsearch：esHost / esUsername / esPassword</li>
     * <li>File：sourceFilePath（源）/ sinkFilePath（目标）</li>
     * <li>Http：sourceUrl</li>
     * <li>RabbitMQ：rabbitmqHost / rabbitmqPort / rabbitmqUsername / rabbitmqPassword /
     * rabbitmqQueue / rabbitmqVHost</li>
     * </ul>
     * 未绑定数据源或数据源为 JDBC 类型时不填充，由渲染后的占位符残留校验给出明确提示。
     * </p>
     *
     * @param placeholders  占位符映射表（输出参数）
     * @param dataSource    数据源实体（可为空）
     * @param connectorType 连接器类型（可为空）
     * @param source        是否为源端（决定 File 等按方向区分占位符名）
     */
    private void fillNonJdbcPlaceholders(Map<String, String> placeholders,
        EtlDataSourceDO dataSource,
        String connectorType,
        boolean source) {
        if (StrUtil.isBlank(connectorType)
            || !EtlConnectorUtils.needsDatasource(connectorType)
            || dataSource == null
            || dataSource.getDbType() == null
            || dataSource.getDbType().isJdbc()) {
            return;
        }
        Map<String, Object> ext = EtlConnectorUtils.parseExtConfig(dataSource.getExtConfigJson());
        if (ext.isEmpty()) {
            return;
        }
        switch (connectorType) {
            case "Kafka" -> {
                putIfNotBlank(placeholders, "kafkaBrokers",
                    EtlConnectorUtils.extValue(ext, "brokers",
                        "bootstrapServers", "bootstrap.servers"));
                putIfNotBlank(placeholders, "kafkaTopic", EtlConnectorUtils.extValue(ext, "topic"));
                putIfNotBlank(placeholders, "consumerGroup", EtlConnectorUtils.extValue(ext,
                    "consumerGroup", "consumer.group"));
            }
            case "Elasticsearch" -> {
                putIfNotBlank(placeholders, "esHost",
                    EtlConnectorUtils.extValue(ext, "hosts", "host"));
                putIfNotBlank(placeholders, "esUsername",
                    EtlConnectorUtils.extValue(ext, "username"));
                putIfNotBlank(placeholders, "esPassword",
                    EtlConnectorUtils.extValue(ext, "password"));
            }
            case "File" -> putIfNotBlank(placeholders, source ? "sourceFilePath" : "sinkFilePath",
                EtlConnectorUtils.extValue(ext, "path"));
            case "Http" -> putIfNotBlank(placeholders, "sourceUrl", EtlConnectorUtils.extValue(ext,
                "url"));
            case "RabbitMQ" -> {
                putIfNotBlank(placeholders, "rabbitmqHost",
                    EtlConnectorUtils.extValue(ext, "host"));
                putIfNotBlank(placeholders, "rabbitmqPort",
                    EtlConnectorUtils.extValue(ext, "port"));
                putIfNotBlank(placeholders, "rabbitmqUsername", EtlConnectorUtils.extValue(ext,
                    "username"));
                putIfNotBlank(placeholders, "rabbitmqPassword", EtlConnectorUtils.extValue(ext,
                    "password"));
                putIfNotBlank(placeholders, "rabbitmqQueue",
                    EtlConnectorUtils.extValue(ext, "queue",
                        "queueName"));
                putIfNotBlank(placeholders, "rabbitmqVHost", EtlConnectorUtils.extValue(ext,
                    "virtualHost", "virtual_host"));
            }
            default -> {
                // 其余连接器（Console 等）无占位符需填充
            }
        }
    }

    /**
     * 仅在值非空时写入占位符映射表
     *
     * @param placeholders 占位符映射表
     * @param key          占位符名
     * @param value        占位符值（可为空）
     */
    private void putIfNotBlank(Map<String, String> placeholders, String key, String value) {
        if (StrUtil.isNotBlank(value)) {
            placeholders.put(key, value);
        }
    }

    /**
     * 解析数据源的 JDBC 驱动类名
     * <p>
     * 优先返回数据源配置的 driverClassName；为空时根据 dbType 推断默认驱动类名，
     * 确保 SeaTunnel JDBC connector 的 driver 必填项始终有值。
     *
     * @param dataSource 数据源实体
     * @return 驱动类名，无法推断时返回空字符串
     */
    private String resolveDriverClassName(EtlDataSourceDO dataSource) {
        if (dataSource.getDriverClassName() != null && !dataSource.getDriverClassName().isBlank()) {
            return dataSource.getDriverClassName();
        }
        if (dataSource.getDbType() == null) {
            return "";
        }
        return switch (dataSource.getDbType()) {
            case MYSQL -> "com.mysql.cj.jdbc.Driver";
            case POSTGRESQL -> "org.postgresql.Driver";
            case OPENGAUSS -> "org.opengauss.Driver";
            case ORACLE -> "oracle.jdbc.OracleDriver";
            case DAMENG -> "dm.jdbc.driver.DmDriver";
            case SQLSERVER -> "com.microsoft.sqlserver.jdbc.SQLServerDriver";
            case KINGBASE -> "com.kingbase8.Driver";
            // 非 JDBC 连接器无 JDBC 驱动
            default -> "";
        };
    }

    /**
     * 解析目标库 schema 占位符取值
     *
     * <p>Oracle/达梦的 save mode 表存在性判断与写入 SQL 都依赖 schema：schema 优先取数据源配置的
     * schemaName，未填写时回退为数据源登录用户名，并按数据字典口径规整为大写，避免小写 schema
     * 匹配不到记录而误判表不存在（Oracle 触发重建，达梦进入 catalog 不支持的建库分支）。
     * 其他库返回空串，SeaTunnel 对空白 schema 会忽略该配置。</p>
     *
     * @param sinkDs 目标数据源实体
     * @return 规整后的 schema，不适用时返回空串
     */
    private String resolveSinkSchema(EtlDataSourceDO sinkDs) {
        if (sinkDs.getDbType() != EtlDbTypeEnum.ORACLE
            && sinkDs.getDbType() != EtlDbTypeEnum.DAMENG) {
            return "";
        }
        String schema = (sinkDs.getSchemaName() != null && !sinkDs.getSchemaName().isBlank())
            ? sinkDs.getSchemaName() : sinkDs.getUsername();
        return schema != null ? normalizeSchema(schema) : "";
    }

    /**
     * 规整 Oracle/达梦 schema：去除首尾空白与包裹双引号，并统一转大写
     *
     * <p>Oracle/达梦数据字典（如 all_tables.owner）统一以大写存储未加引号的标识符，
     * save mode 表存在性判断使用小写 schema 会匹配不到记录，误判表不存在而执行重建。</p>
     *
     * @param schema 原始 schema 值
     * @return 规整后的大写 schema
     */
    private String normalizeSchema(String schema) {
        String value = schema.trim();
        if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
            value = value.substring(1, value.length() - 1).trim();
        }
        return value.toUpperCase();
    }

    /**
     * JDBC source 专属字段集合，CDC 模式下合并 source 参数时需排除（MySQL-CDC 插件不支持）
     */
    private static final java.util.Set<String> JDBC_SOURCE_ONLY_FIELDS = java.util.Set
        .of("fetchSize", "retryTimes", "retryInterval");

    /**
     * 合并连接器额外参数到渲染后的配置 JSON
     * <p>
     * 将 sourceConnectorConfigJson / sinkConnectorConfigJson 中的额外参数
     * 合并到 source/sink 节点的第一个元素中（不覆盖已有字段）。
     * CDC 模式下合并 source 参数时排除 JDBC 专属字段（fetchSize/retryTimes/retryInterval），
     * 避免 MySQL-CDC 插件报 Unknown option。
     *
     * @param renderedJson              渲染后的配置 JSON
     * @param sourceConnectorConfigJson 源连接器额外参数 JSON（可为空）
     * @param sinkConnectorConfigJson   目标连接器额外参数 JSON（可为空）
     * @param syncMode                  同步模式
     * @param sourceType                源连接器类型（以 -CDC 结尾时排除 JDBC 专属 source 参数）
     * @return 合并后的配置 JSON
     */
    private String mergeConnectorExtraParams(String renderedJson,
        String sourceConnectorConfigJson,
        String sinkConnectorConfigJson,
        EtlSyncModeEnum syncMode,
        String sourceType) {
        if ((sourceConnectorConfigJson == null || sourceConnectorConfigJson
            .isBlank()) && (sinkConnectorConfigJson == null || sinkConnectorConfigJson.isBlank())) {
            return renderedJson;
        }
        try {
            ObjectMapper mapper = new ObjectMapper();
            ObjectNode root = (ObjectNode) mapper.readTree(renderedJson);
            if (root.has("source") && root.get("source").isArray()
                && !root.get("source").isEmpty()) {
                ObjectNode firstSource = (ObjectNode) root.get("source").get(0);
                // CDC 模式下排除 JDBC source 专属参数，避免 MySQL-CDC 插件报 Unknown option
                java.util.Set<String> sourceExcludes =
                    (sourceType != null && sourceType.endsWith("-CDC"))
                        ? JDBC_SOURCE_ONLY_FIELDS
                        : java.util.Set.of();
                mergeJsonFields(firstSource, sourceConnectorConfigJson, mapper, sourceExcludes);
            }
            if (root.has("sink") && root.get("sink").isArray() && !root.get("sink").isEmpty()) {
                ObjectNode firstSink = (ObjectNode) root.get("sink").get(0);
                mergeJsonFields(firstSink, sinkConnectorConfigJson, mapper, java.util.Set.of());
            }
            return mapper.writeValueAsString(root);
        } catch (Exception e) {
            return renderedJson;
        }
    }

    /**
     * 将额外参数 JSON 中的字段合并到目标节点（不覆盖已有字段）
     *
     * @param target        目标节点
     * @param extraJson     额外参数 JSON
     * @param mapper        ObjectMapper
     * @param excludeFields 需排除的字段集合（可为空集合）
     */
    private void mergeJsonFields(ObjectNode target,
        String extraJson,
        ObjectMapper mapper,
        java.util.Set<String> excludeFields) throws Exception {
        if (extraJson == null || extraJson.isBlank()) {
            return;
        }
        JsonNode extra = mapper.readTree(extraJson);
        if (extra.isObject()) {
            extra.properties().forEach(entry -> {
                if (excludeFields != null && excludeFields.contains(entry.getKey())) {
                    return;
                }
                JsonNode existing = target.get(entry.getKey());
                // 目标节点不存在该字段，或该字段值仍是未替换的占位符（骨架默认值）时写入用户配置，
                // 使非 JDBC 连接器（Kafka/ES 等）可以直接在任务侧覆盖 brokers/path/url 等参数
                if (existing == null || isUnresolvedPlaceholder(existing)) {
                    target.set(entry.getKey(), entry.getValue());
                }
            });
        }
    }

    /**
     * 判断 JSON 节点值是否为未被替换的占位符（形如 ${kafkaBrokers}）
     *
     * @param node JSON 节点
     * @return true：节点为形如 ${xxx} 的未替换占位符
     */
    private boolean isUnresolvedPlaceholder(JsonNode node) {
        if (node == null || !node.isTextual()) {
            return false;
        }
        String text = node.asText();
        return text.length() > 3 && text.startsWith("${") && text.endsWith("}");
    }

    /**
     * 查询任务的最新版本记录 ID
     *
     * @param jobId 任务 ID
     * @return 最新版本记录 ID，无记录时返回 null
     */
    private Long latestVersionId(Long jobId) {
        EtlJobVersionDO version =
            jobVersionMapper.selectOne(com.baomidou.mybatisplus.core.toolkit.Wrappers
                .lambdaQuery(EtlJobVersionDO.class)
                .eq(EtlJobVersionDO::getJobId, jobId)
                .orderByDesc(EtlJobVersionDO::getVersionNo)
                .last("LIMIT 1"));
        return version == null ? null : version.getId();
    }

    /**
     * 查询任务的最新版本号
     *
     * @param jobId 任务 ID
     * @return 最新版本号，无记录时返回 0
     */
    private int latestVersionNo(Long jobId) {
        EtlJobVersionDO version =
            jobVersionMapper.selectOne(com.baomidou.mybatisplus.core.toolkit.Wrappers
                .lambdaQuery(EtlJobVersionDO.class)
                .eq(EtlJobVersionDO::getJobId, jobId)
                .orderByDesc(EtlJobVersionDO::getVersionNo)
                .last("LIMIT 1"));
        return version == null || version.getVersionNo() == null ? 0 : version.getVersionNo();
    }

    @Override
    public Map<String, Object> previewRenderedConfig(Long id) {
        EtlJobDO job = baseMapper.selectById(id);
        if (job == null) {
            throw new BadRequestException("任务不存在");
        }
        // 查出源数据源和目标数据源
        EtlDataSourceDO sourceDs = job.getSourceDatasourceId() != null
            ? dataSourceMapper.selectById(job.getSourceDatasourceId())
            : null;
        EtlDataSourceDO sinkDs = job.getSinkDatasourceId() != null
            ? dataSourceMapper.selectById(job.getSinkDatasourceId())
            : null;
        Map<String, String> placeholders = buildPlaceholders(sourceDs, sinkDs, job);
        // 渲染配置（不保存）：按编辑器模式分流
        String renderedConfig;
        if ("DAG".equalsIgnoreCase(job.getEditorMode()) && job.getDagJson() != null
            && !job.getDagJson().isBlank()) {
            renderedConfig = dagRenderService.render(job.getJobCode(), job.getId(), 0,
                job.getDagJson(), placeholders);
        } else {
            renderedConfig = renderService.render(job.getJobCode(), job.getId(), 0,
                job.getJobConfigJson(), job
                    .getIncrementalConfigJson(),
                job.getFieldMappingJson(), job.getTransformConfigJson(), job
                    .getSyncMode(),
                job.getSourceTable(), job.getSourceSql(), job.getSinkTable(), job
                    .getIncrementalColumn(),
                job.getIncrementalMode(), job.getIncrementalStartValue(), job
                    .getLastIncrementalValue(),
                job.getIncrementalWindowSeconds(), placeholders, job
                    .getMultiTableMappingJson(),
                job.getSinkPrimaryKeys(), job.getWriteMode(), job
                    .getSourceType());
            renderedConfig =
                mergeConnectorExtraParams(renderedConfig, job.getSourceConnectorConfigJson(), job
                    .getSinkConnectorConfigJson(), job.getSyncMode(), job.getSourceType());
        }
        Map<String, Object> result = new HashMap<>();
        // 预览返回前脱敏：前端不需要、也不应看到数据源明文密码
        result.put("renderedConfig", EtlSecretUtils.mask(renderedConfig));
        result.put("placeholders", placeholders.keySet());
        // 预览不阻断：将未替换的占位符作为告警返回，便于用户补齐连接信息后再发布
        result.put("unresolvedPlaceholders", renderService
            .findUnresolvedPlaceholders(renderedConfig));
        return result;
    }

    @Override
    public Map<String, Object> previewRenderedConfigByForm(EtlJobReq req) {
        // 查出源数据源和目标数据源
        EtlDataSourceDO sourceDs = req.getSourceDatasourceId() != null
            ? dataSourceMapper.selectById(req.getSourceDatasourceId())
            : null;
        EtlDataSourceDO sinkDs = req.getSinkDatasourceId() != null
            ? dataSourceMapper.selectById(req.getSinkDatasourceId())
            : null;
        Map<String, String> placeholders =
            buildPlaceholders(sourceDs, sinkDs, req.getSourceTable(), req
                .getSinkTable(), req.getSourceType(), req.getSinkType());
        // 渲染配置（不读 DB、不保存，jobId/versionNo 传 0）
        String renderedConfig = renderService.render(req.getJobCode(), req.getId(), 0,
            req.getJobConfigJson(), req
                .getIncrementalConfigJson(),
            req.getFieldMappingJson(), req.getTransformConfigJson(), req.getSyncMode(), req
                .getSourceTable(),
            req.getSourceSql(), req.getSinkTable(), req.getIncrementalColumn(), req
                .getIncrementalMode(),
            req.getIncrementalStartValue(), null, req
                .getIncrementalWindowSeconds(),
            placeholders, req.getMultiTableMappingJson(), req
                .getSinkPrimaryKeys(),
            req.getWriteMode(), req.getSourceType());
        renderedConfig =
            mergeConnectorExtraParams(renderedConfig, req.getSourceConnectorConfigJson(), req
                .getSinkConnectorConfigJson(), req.getSyncMode(), req.getSourceType());
        Map<String, Object> result = new HashMap<>();
        result.put("renderedConfig", EtlSecretUtils.mask(renderedConfig));
        result.put("placeholders", placeholders.keySet());
        result.put("unresolvedPlaceholders", renderService
            .findUnresolvedPlaceholders(renderedConfig));
        return result;
    }

    @Override
    public Map<String, Object> exportJob(Long id) {
        EtlJobDO job = baseMapper.selectById(id);
        if (job == null) {
            throw new BadRequestException("任务不存在");
        }
        Map<String, Object> exportData = new HashMap<>();
        exportData.put("jobName", job.getJobName());
        exportData.put("jobCode", job.getJobCode());
        exportData.put("categoryId", job.getCategoryId());
        exportData.put("jobMode", job.getJobMode());
        exportData.put("syncMode", job.getSyncMode());
        exportData.put("sourceTable", job.getSourceTable());
        exportData.put("sourceSql", job.getSourceSql());
        exportData.put("sinkTable", job.getSinkTable());
        exportData.put("incrementalColumn", job.getIncrementalColumn());
        exportData.put("incrementalMode", job.getIncrementalMode());
        exportData.put("incrementalStartValue", job.getIncrementalStartValue());
        exportData.put("incrementalWindowSeconds", job.getIncrementalWindowSeconds());
        exportData.put("sourceType", job.getSourceType());
        exportData.put("sinkType", job.getSinkType());
        exportData.put("sourceDatasourceId", job.getSourceDatasourceId());
        exportData.put("sinkDatasourceId", job.getSinkDatasourceId());
        exportData.put("transformConfigJson", job.getTransformConfigJson());
        exportData.put("jobConfigJson", job.getJobConfigJson());
        exportData.put("dagJson", job.getDagJson());
        exportData.put("editorMode", job.getEditorMode());
        exportData.put("fieldMappingJson", job.getFieldMappingJson());
        exportData.put("incrementalConfigJson", job.getIncrementalConfigJson());
        exportData.put("sourceConnectorConfigJson", job.getSourceConnectorConfigJson());
        exportData.put("sinkConnectorConfigJson", job.getSinkConnectorConfigJson());
        exportData.put("multiTableMappingJson", job.getMultiTableMappingJson());
        exportData.put("sinkPrimaryKeys", job.getSinkPrimaryKeys());
        exportData.put("writeMode", job.getWriteMode());
        exportData.put("remark", job.getRemark());
        return exportData;
    }

    @Override
    public Long importJob(Map<String, Object> config) {
        EtlJobReq req = new EtlJobReq();
        req.setJobName((String) config.get("jobName"));
        req.setJobCode((String) config.get("jobCode"));
        req.setCategoryId(config.get("categoryId") != null
            ? Long.valueOf(config.get("categoryId").toString()) : null);
        req.setJobMode(config.get("jobMode") != null
            ? top.continew.admin.etl.enums.EtlJobModeEnum.valueOf(config.get("jobMode").toString())
            : null);
        req.setSyncMode(config.get("syncMode") != null
            ? EtlSyncModeEnum.valueOf(config.get("syncMode").toString())
            : null);
        req.setSourceTable((String) config.get("sourceTable"));
        req.setSourceSql((String) config.get("sourceSql"));
        req.setSinkTable((String) config.get("sinkTable"));
        req.setIncrementalColumn((String) config.get("incrementalColumn"));
        req.setIncrementalMode((String) config.get("incrementalMode"));
        req.setIncrementalStartValue((String) config.get("incrementalStartValue"));
        req.setIncrementalWindowSeconds(config.get("incrementalWindowSeconds") != null
            ? Integer.valueOf(config.get("incrementalWindowSeconds").toString())
            : null);
        req.setSourceType((String) config.get("sourceType"));
        req.setSinkType((String) config.get("sinkType"));
        req.setSourceDatasourceId(config.get("sourceDatasourceId") != null
            ? Long.valueOf(config.get("sourceDatasourceId").toString())
            : null);
        req.setSinkDatasourceId(config.get("sinkDatasourceId") != null
            ? Long.valueOf(config.get("sinkDatasourceId").toString())
            : null);
        req.setTransformConfigJson((String) config.get("transformConfigJson"));
        req.setJobConfigJson((String) config.get("jobConfigJson"));
        req.setDagJson((String) config.get("dagJson"));
        req.setEditorMode((String) config.get("editorMode"));
        req.setFieldMappingJson((String) config.get("fieldMappingJson"));
        req.setIncrementalConfigJson((String) config.get("incrementalConfigJson"));
        req.setSourceConnectorConfigJson((String) config.get("sourceConnectorConfigJson"));
        req.setSinkConnectorConfigJson((String) config.get("sinkConnectorConfigJson"));
        req.setMultiTableMappingJson((String) config.get("multiTableMappingJson"));
        req.setSinkPrimaryKeys((String) config.get("sinkPrimaryKeys"));
        req.setWriteMode(config.get("writeMode") != null
            ? top.continew.admin.etl.enums.EtlWriteModeEnum
                .valueOf(config.get("writeMode").toString())
            : null);
        req.setRemark((String) config.get("remark"));

        // 检查任务编码是否重复
        String jobCode = req.getJobCode();
        if (jobCode != null) {
            LambdaQueryWrapper<EtlJobDO> qw = new LambdaQueryWrapper<>();
            qw.eq(EtlJobDO::getJobCode, jobCode);
            long count = baseMapper.selectCount(qw);
            if (count > 0) {
                req.setJobCode(jobCode + "_import");
            }
        }

        // 创建任务
        EtlJobDO job = BeanUtil.toBean(req, EtlJobDO.class);
        job.setStatus(EtlJobStatusEnum.DRAFT);
        job.setVersionNo(0);
        job.setPublishedConfigJson(null);
        job.setScheduleJobId(null);
        job.setLastEngineJobId(null);
        job.setScheduleStatus(EtlScheduleStatusEnum.UNBOUND);
        baseMapper.insert(job);
        return job.getId();
    }

    @Override
    public EtlJobVersionDO getVersionDetail(Long jobId, Long versionId) {
        EtlJobVersionDO version = jobVersionMapper.selectById(versionId);
        if (version == null || !jobId.equals(version.getJobId())) {
            throw new BadRequestException("版本不存在");
        }
        // 版本详情同时服务于前端展示与回退：回退写回的也应是脱敏快照，
        // 历史版本中的明文密码在此统一清掉，提交时再按 _continew.credentials 注入
        version.setConfigSnapshotJson(EtlSecretUtils.mask(version.getConfigSnapshotJson()));
        version.setRenderedConfigJson(EtlSecretUtils.mask(version.getRenderedConfigJson()));
        return version;
    }

    @Override
    public EtlJobResp rollbackVersion(Long jobId, Long versionId) {
        EtlJobDO job = baseMapper.selectById(jobId);
        if (job == null) {
            throw new BadRequestException("任务不存在");
        }
        EtlJobVersionDO version = getVersionDetail(jobId, versionId);
        // 从版本快照恢复任务配置和已发布配置
        job.setJobConfigJson(version.getConfigSnapshotJson());
        job.setPublishedConfigJson(version.getRenderedConfigJson());
        job.setVersionNo(version.getVersionNo());
        job.setStatus(EtlJobStatusEnum.PUBLISHED);
        baseMapper.updateById(job);
        return BeanUtil.toBean(job, EtlJobResp.class);
    }
}

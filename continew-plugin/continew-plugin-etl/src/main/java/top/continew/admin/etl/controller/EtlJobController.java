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

package top.continew.admin.etl.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import top.continew.admin.common.base.controller.BaseController;
import top.continew.admin.etl.annotation.ConditionalOnEnabledEtl;
import top.continew.admin.etl.client.SeaTunnelEngineClient;
import top.continew.admin.etl.enums.EtlTriggerTypeEnum;
import top.continew.admin.etl.model.entity.EtlJobVersionDO;
import top.continew.admin.etl.model.query.EtlJobInstanceQuery;
import top.continew.admin.etl.model.query.EtlJobQuery;
import top.continew.admin.etl.model.req.EtlJobPublishReq;
import top.continew.admin.etl.model.req.EtlJobReq;
import top.continew.admin.etl.model.req.EtlJobScheduleReq;
import top.continew.admin.etl.model.resp.EtlJobInstanceResp;
import top.continew.admin.etl.model.resp.EtlJobResp;
import top.continew.admin.etl.service.EtlJobInstanceService;
import top.continew.admin.etl.service.EtlJobService;
import top.continew.starter.extension.crud.annotation.CrudRequestMapping;
import top.continew.starter.extension.crud.enums.Api;
import top.continew.starter.extension.crud.model.query.PageQuery;
import top.continew.starter.extension.crud.model.resp.PageResp;
import top.continew.starter.web.model.R;

import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;

/**
 * ETL 任务管理 API
 *
 * @author continew
 * @since 2026/7/21
 */
@Tag(name = "ETL 任务管理 API")
@RestController
@ConditionalOnEnabledEtl
@RequiredArgsConstructor
@CrudRequestMapping(value = "/etl/job",
    api = {Api.PAGE, Api.GET, Api.CREATE, Api.UPDATE, Api.DELETE})
public class EtlJobController
    extends BaseController<EtlJobService, EtlJobResp, EtlJobResp, EtlJobQuery, EtlJobReq> {

    private final EtlJobInstanceService instanceService;
    private final SeaTunnelEngineClient seaTunnelEngineClient;

    @Operation(summary = "发布任务", description = "发布任务配置，生成版本快照")
    @Parameter(name = "id", description = "任务 ID", example = "1", in = ParameterIn.PATH)
    @SaCheckPermission("etl:job:publish")
    @PostMapping("/publish/{id}")
    public EtlJobResp publish(@PathVariable Long id, @RequestBody @Valid EtlJobPublishReq req) {
        return baseService.publish(id, req);
    }

    @Operation(summary = "执行任务", description = "手动触发任务执行")
    @Parameter(name = "id", description = "任务 ID", example = "1", in = ParameterIn.PATH)
    @SaCheckPermission("etl:job:trigger")
    @PostMapping("/trigger/{id}")
    public EtlJobInstanceResp trigger(@PathVariable Long id) {
        return baseService.trigger(id, EtlTriggerTypeEnum.MANUAL);
    }

    @Operation(summary = "停用任务", description = "停用已发布的任务")
    @Parameter(name = "id", description = "任务 ID", example = "1", in = ParameterIn.PATH)
    @SaCheckPermission("etl:job:update")
    @PostMapping("/disable/{id}")
    public EtlJobResp disable(@PathVariable Long id) {
        return baseService.disable(id);
    }

    @Operation(summary = "启用任务", description = "启用已停用的任务")
    @Parameter(name = "id", description = "任务 ID", example = "1", in = ParameterIn.PATH)
    @SaCheckPermission("etl:job:update")
    @PostMapping("/enable/{id}")
    public EtlJobResp enable(@PathVariable Long id) {
        return baseService.enable(id);
    }

    @Operation(summary = "启用调度", description = "为任务启用定时调度")
    @Parameter(name = "id", description = "任务 ID", example = "1", in = ParameterIn.PATH)
    @SaCheckPermission("etl:job:schedule")
    @PostMapping("/schedule/enable/{id}")
    public EtlJobResp enableSchedule(@PathVariable Long id,
        @RequestBody @Valid EtlJobScheduleReq req) {
        return baseService.enableSchedule(id, req);
    }

    @Operation(summary = "停用调度", description = "停用任务的定时调度")
    @Parameter(name = "id", description = "任务 ID", example = "1", in = ParameterIn.PATH)
    @SaCheckPermission("etl:job:schedule")
    @PostMapping("/schedule/disable/{id}")
    public EtlJobResp disableSchedule(@PathVariable Long id) {
        return baseService.disableSchedule(id);
    }

    @Operation(summary = "查询版本列表", description = "查询任务的发布版本列表")
    @Parameter(name = "id", description = "任务 ID", example = "1", in = ParameterIn.PATH)
    @SaCheckPermission("etl:job:list")
    @GetMapping("/versions/{id}")
    public List<Map<String, Object>> listVersions(@PathVariable Long id) {
        return baseService.listVersions(id);
    }

    @Operation(summary = "查询版本详情", description = "查询指定版本的配置快照和渲染后配置")
    @Parameter(name = "id", description = "任务 ID", example = "1", in = ParameterIn.PATH)
    @Parameter(name = "versionId", description = "版本记录 ID", example = "10", in = ParameterIn.PATH)
    @SaCheckPermission("etl:job:list")
    @GetMapping("/versions/{id}/{versionId}")
    public R<EtlJobVersionDO> getVersionDetail(@PathVariable Long id,
        @PathVariable Long versionId) {
        return R.ok(baseService.getVersionDetail(id, versionId));
    }

    @Operation(summary = "回退到指定版本", description = "将任务配置恢复为指定版本快照内容，版本号设为回退版本号")
    @Parameter(name = "id", description = "任务 ID", example = "1", in = ParameterIn.PATH)
    @Parameter(name = "versionId", description = "版本记录 ID", example = "10", in = ParameterIn.PATH)
    @SaCheckPermission("etl:job:publish")
    @PostMapping("/versions/rollback/{id}/{versionId}")
    public R<EtlJobResp> rollbackVersion(@PathVariable Long id, @PathVariable Long versionId) {
        return R.ok(baseService.rollbackVersion(id, versionId));
    }

    @Operation(summary = "查询任务实例列表", description = "分页查询指定任务的运行实例")
    @Parameter(name = "id", description = "任务 ID", example = "1", in = ParameterIn.PATH)
    @SaCheckPermission("etl:instance:list")
    @GetMapping("/{id}/instances")
    public PageResp<EtlJobInstanceResp> listInstances(@PathVariable Long id,
        EtlJobInstanceQuery query,
        PageQuery pageQuery) {
        query.setJobId(id);
        return instanceService.page(query, pageQuery);
    }

    @Operation(summary = "复制任务", description = "复制已有任务生成一个新的草稿任务")
    @Parameter(name = "id", description = "原任务 ID", example = "1", in = ParameterIn.PATH)
    @SaCheckPermission("etl:job:copy")
    @PostMapping("/{id}/copy")
    public Long copy(@PathVariable Long id) {
        return baseService.copyJob(id);
    }

    @Operation(summary = "检查 SeaTunnel 引擎连接", description = "测试 SeaTunnel Engine REST API 是否可达")
    @GetMapping("/health")
    public Map<String, Object> healthCheck() {
        return seaTunnelEngineClient.checkEngineHealth();
    }

    @Operation(summary = "预览渲染配置", description = "预览任务配置渲染后的结果（不保存）")
    @Parameter(name = "id", description = "任务 ID", example = "1", in = ParameterIn.PATH)
    @SaCheckPermission("etl:job:list")
    @GetMapping("/preview/{id}")
    public Map<String, Object> previewConfig(@PathVariable Long id) {
        return baseService.previewRenderedConfig(id);
    }

    @Operation(summary = "实时预览渲染配置", description = "基于当前表单数据预览渲染配置（不读 DB、不保存）")
    @SaCheckPermission("etl:job:list")
    @PostMapping("/preview-form")
    public Map<String, Object> previewConfigByForm(@RequestBody EtlJobReq req) {
        return baseService.previewRenderedConfigByForm(req);
    }

    /**
     * 批量删除任务
     *
     * @param ids 任务 ID 列表
     * @return 操作结果
     */
    @Operation(summary = "批量删除任务", description = "批量删除任务，运行中的任务不允许删除")
    @SaCheckPermission("etl:job:delete")
    @PostMapping("/batch/delete")
    public R<Void> batchDelete(@RequestBody List<Long> ids) {
        baseService.delete(ids);
        return R.ok();
    }

    /**
     * 批量启用任务
     *
     * @param ids 任务 ID 列表
     * @return 操作结果
     */
    @Operation(summary = "批量启用任务", description = "批量启用已停用的任务")
    @SaCheckPermission("etl:job:update")
    @PostMapping("/batch/enable")
    public R<Void> batchEnable(@RequestBody List<Long> ids) {
        ids.forEach(baseService::enable);
        return R.ok();
    }

    /**
     * 批量停用任务
     *
     * @param ids 任务 ID 列表
     * @return 操作结果
     */
    @Operation(summary = "批量停用任务", description = "批量停用已发布的任务")
    @SaCheckPermission("etl:job:update")
    @PostMapping("/batch/disable")
    public R<Void> batchDisable(@RequestBody List<Long> ids) {
        ids.forEach(baseService::disable);
        return R.ok();
    }

    /**
     * 导出任务配置
     *
     * @param id 任务 ID
     * @return 任务配置 JSON
     */
    @Operation(summary = "导出任务配置", description = "导出任务配置为 JSON 格式")
    @Parameter(name = "id", description = "任务 ID", example = "1", in = ParameterIn.PATH)
    @SaCheckPermission("etl:job:list")
    @GetMapping("/export/{id}")
    public Map<String, Object> exportJob(@PathVariable Long id) {
        return baseService.exportJob(id);
    }

    /**
     * 导入任务配置
     *
     * @param config 任务配置 JSON
     * @return 新任务 ID
     */
    @Operation(summary = "导入任务配置", description = "从 JSON 配置导入任务")
    @SaCheckPermission("etl:job:create")
    @PostMapping("/import")
    public Long importJob(@RequestBody Map<String, Object> config) {
        return baseService.importJob(config);
    }
}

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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import top.continew.admin.etl.annotation.ConditionalOnEnabledEtl;
import top.continew.admin.etl.model.query.EtlJobInstanceQuery;
import top.continew.admin.etl.model.resp.EtlJobInstanceResp;
import top.continew.admin.etl.service.EtlJobInstanceService;
import top.continew.starter.extension.crud.model.query.PageQuery;
import top.continew.starter.extension.crud.model.resp.PageResp;

import java.util.List;

/**
 * ETL 任务实例管理 API
 *
 * @author continew
 * @since 2026/7/21
 */
@Tag(name = "ETL 任务实例管理 API")
@RestController
@ConditionalOnEnabledEtl
@RequiredArgsConstructor
@RequestMapping("/etl/job-instance")
public class EtlJobInstanceController {

    private final EtlJobInstanceService baseService;

    @Operation(summary = "分页查询实例列表", description = "分页查询任务实例列表")
    @SaCheckPermission("etl:instance:list")
    @GetMapping
    public PageResp<EtlJobInstanceResp> page(EtlJobInstanceQuery query, PageQuery pageQuery) {
        return baseService.page(query, pageQuery);
    }

    @Operation(summary = "查询实例详情", description = "查询任务实例详情")
    @Parameter(name = "id", description = "实例 ID", example = "1", in = ParameterIn.PATH)
    @SaCheckPermission("etl:instance:list")
    @GetMapping("/{id}")
    public EtlJobInstanceResp get(@PathVariable Long id) {
        return baseService.get(id);
    }

    @Operation(summary = "停止实例", description = "停止运行中的任务实例")
    @Parameter(name = "id", description = "实例 ID", example = "1", in = ParameterIn.PATH)
    @SaCheckPermission("etl:instance:stop")
    @PostMapping("/stop/{id}")
    public EtlJobInstanceResp stop(@PathVariable Long id) {
        return baseService.stop(id);
    }

    @Operation(summary = "重跑实例", description = "基于历史实例重跑任务")
    @Parameter(name = "id", description = "实例 ID", example = "1", in = ParameterIn.PATH)
    @SaCheckPermission("etl:instance:rerun")
    @PostMapping("/rerun/{id}")
    public EtlJobInstanceResp rerun(@PathVariable Long id) {
        return baseService.rerun(id);
    }

    @Operation(summary = "删除实例历史", description = "批量删除已结束的实例历史，运行中实例不允许删除")
    @SaCheckPermission("etl:instance:delete")
    @PostMapping("/batch/delete")
    public void delete(@RequestBody List<Long> ids) {
        baseService.delete(ids);
    }

    @Operation(summary = "清理实例历史", description = "按保留天数清理已结束的实例历史，未指定时使用配置默认值")
    @Parameter(name = "retentionDays",
        description = "保留天数（为空时取配置 continew.plugin.etl.cleanup.retention-days）",
        example = "30", in = ParameterIn.QUERY)
    @SaCheckPermission("etl:instance:clean")
    @PostMapping("/cleanup")
    public int cleanup(@RequestParam(required = false) Integer retentionDays) {
        return baseService.cleanup(retentionDays);
    }
}

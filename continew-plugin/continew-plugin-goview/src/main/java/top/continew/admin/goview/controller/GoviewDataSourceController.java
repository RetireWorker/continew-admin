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

package top.continew.admin.goview.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import top.continew.admin.common.config.TenantExtensionProperties;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.admin.goview.model.query.GoviewDataSourceQuery;
import top.continew.admin.goview.model.req.GoviewDataSourceReq;
import top.continew.admin.goview.model.req.GoviewDataSourceTestReq;
import top.continew.admin.goview.model.req.GoviewDataSourceUpdateReq;
import top.continew.admin.goview.model.resp.GoviewDataSourceResp;
import top.continew.admin.goview.model.resp.GoviewTableColumnResp;
import top.continew.admin.goview.model.resp.GoviewTestConnectionResp;
import top.continew.admin.goview.service.GoviewDataSourceService;
import top.continew.starter.extension.crud.model.resp.PageResp;

import jakarta.validation.Valid;
import java.util.List;

/**
 * GoView 外部数据源管理 API
 *
 * <p>
 * 仅管理员角色持有 {@code report:goview:datasource:*} 权限；密码入参为 RSA 密文，响应只回
 * {@code hasPassword}。
 * </p>
 *
 * @author wyf
 * @since 5.0.0
 */
@Tag(name = "GoView 数据源管理 API")
@RestController
@RequestMapping("/goview/admin/datasources")
@RequiredArgsConstructor
public class GoviewDataSourceController {

    private final GoviewDataSourceService goviewDataSourceService;
    private final TenantExtensionProperties tenantExtensionProperties;

    /**
     * 分页查询数据源。
     *
     * @param query 查询参数
     * @return 分页结果
     */
    @Operation(summary = "分页查询数据源")
    @SaCheckPermission("report:goview:datasource:list")
    @GetMapping
    public PageResp<GoviewDataSourceResp> page(@Valid GoviewDataSourceQuery query) {
        return PageResp.build(goviewDataSourceService.page(query, this.tenantId()));
    }

    /**
     * 新增数据源。
     *
     * @param req 创建参数
     * @return 数据源 ID
     */
    @Operation(summary = "新增数据源")
    @SaCheckPermission("report:goview:datasource:create")
    @PostMapping
    public Long create(@Valid @RequestBody GoviewDataSourceReq req) {
        return goviewDataSourceService.create(req, this.tenantId(), UserContextHolder.getUserId());
    }

    /**
     * 修改数据源。
     *
     * @param id  数据源 ID
     * @param req 修改参数
     */
    @Operation(summary = "修改数据源", description = "密码留空表示不修改")
    @SaCheckPermission("report:goview:datasource:edit")
    @PutMapping("/{id}")
    public void update(@PathVariable Long id,
        @Valid @RequestBody GoviewDataSourceUpdateReq req) {
        req.setId(id);
        goviewDataSourceService.update(req, this.tenantId(), UserContextHolder.getUserId());
    }

    /**
     * 删除数据源。
     *
     * @param id 数据源 ID
     */
    @Operation(summary = "删除数据源", description = "被数据集引用时拒绝")
    @SaCheckPermission("report:goview:datasource:delete")
    @DeleteMapping("/{id}")
    public void delete(@PathVariable Long id) {
        goviewDataSourceService.delete(id, this.tenantId(), UserContextHolder.getUserId());
    }

    /**
     * 测试未保存的数据源连接。
     *
     * @param req 测试参数
     * @return 测试结果
     */
    @Operation(summary = "测试连接", description = "未保存亦可测试，编辑态留空密码时回落已存密码")
    @SaCheckPermission("report:goview:datasource:test")
    @PostMapping("/test")
    public GoviewTestConnectionResp test(@Valid @RequestBody GoviewDataSourceTestReq req) {
        return goviewDataSourceService.testConnection(req, this.tenantId());
    }

    /**
     * 测试已保存的数据源连接。
     *
     * @param id 数据源 ID
     * @return 测试结果
     */
    @Operation(summary = "测试已保存连接", description = "5 秒连接超时")
    @SaCheckPermission("report:goview:datasource:test")
    @PostMapping("/{id}/test")
    public GoviewTestConnectionResp test(@PathVariable Long id) {
        return goviewDataSourceService.testConnection(id, this.tenantId());
    }

    /**
     * 查询数据源表清单。
     *
     * @param id 数据源 ID
     * @return 表名列表
     */
    @Operation(summary = "查询表清单")
    @SaCheckPermission("report:goview:datasource:list")
    @GetMapping("/{id}/tables")
    public List<String> tables(@PathVariable Long id) {
        return goviewDataSourceService.listTables(id, this.tenantId());
    }

    /**
     * 查询表字段清单。
     *
     * @param id    数据源 ID
     * @param table 表名
     * @return 字段列表
     */
    @Operation(summary = "查询表字段")
    @SaCheckPermission("report:goview:datasource:list")
    @GetMapping("/{id}/tables/{table}/columns")
    public List<GoviewTableColumnResp> columns(@PathVariable Long id,
        @PathVariable String table) {
        return goviewDataSourceService.listColumns(id, table, this.tenantId());
    }

    private Long tenantId() {
        Long tenantId = UserContextHolder.getTenantId();
        // 租户插件关闭时登录态没有租户归属，数据统一落在默认租户
        return tenantId == null ? tenantExtensionProperties.getDefaultTenantId() : tenantId;
    }
}

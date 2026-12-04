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
import top.continew.admin.goview.model.query.GoviewDatasetQuery;
import top.continew.admin.goview.model.req.GoviewDatasetReq;
import top.continew.admin.goview.model.req.GoviewDatasetUpdateReq;
import top.continew.admin.goview.model.resp.GoviewDatasetPreviewResp;
import top.continew.admin.goview.model.resp.GoviewDatasetResp;
import top.continew.admin.goview.service.GoviewDatasetService;
import top.continew.starter.extension.crud.model.resp.PageResp;

import jakarta.validation.Valid;
import java.util.Map;

/**
 * GoView 数据集管理 API
 *
 * <p>
 * 仅管理员角色持有 {@code report:goview:dataset:*} 权限；预览与运行时共用只读执行器。
 * </p>
 *
 * @author wyf
 * @since 5.0.0
 */
@Tag(name = "GoView 数据集管理 API")
@RestController
@RequestMapping("/goview/admin/datasets")
@RequiredArgsConstructor
public class GoviewDatasetController {

    private final GoviewDatasetService goviewDatasetService;
    private final TenantExtensionProperties tenantExtensionProperties;

    /**
     * 分页查询数据集。
     *
     * @param query 查询参数
     * @return 分页结果
     */
    @Operation(summary = "分页查询数据集")
    @SaCheckPermission("report:goview:dataset:list")
    @GetMapping
    public PageResp<GoviewDatasetResp> page(@Valid GoviewDatasetQuery query) {
        return PageResp.build(goviewDatasetService.page(query, this.tenantId()));
    }

    /**
     * 新增数据集。
     *
     * @param req 创建参数
     * @return 数据集 ID
     */
    @Operation(summary = "新增数据集", description = "保存前校验只读 SELECT 与参数声明")
    @SaCheckPermission("report:goview:dataset:create")
    @PostMapping
    public Long create(@Valid @RequestBody GoviewDatasetReq req) {
        return goviewDatasetService.create(req, this.tenantId(), UserContextHolder.getUserId());
    }

    /**
     * 修改数据集。
     *
     * @param id  数据集 ID
     * @param req 修改参数
     */
    @Operation(summary = "修改数据集")
    @SaCheckPermission("report:goview:dataset:edit")
    @PutMapping("/{id}")
    public void update(@PathVariable Long id, @Valid @RequestBody GoviewDatasetUpdateReq req) {
        req.setId(id);
        goviewDatasetService.update(req, this.tenantId(), UserContextHolder.getUserId());
    }

    /**
     * 删除数据集。
     *
     * @param id 数据集 ID
     */
    @Operation(summary = "删除数据集")
    @SaCheckPermission("report:goview:dataset:delete")
    @DeleteMapping("/{id}")
    public void delete(@PathVariable Long id) {
        goviewDatasetService.delete(id, this.tenantId(), UserContextHolder.getUserId());
    }

    /**
     * 带参预览数据集。
     *
     * @param id     数据集 ID
     * @param params 扁平参数映射
     * @return 预览结果
     */
    @Operation(summary = "预览数据集", description = "请求体为扁平参数映射，空结果也返回列元信息")
    @SaCheckPermission("report:goview:dataset:list")
    @PostMapping("/{id}/preview")
    public GoviewDatasetPreviewResp preview(@PathVariable Long id,
        @RequestBody(required = false) Map<String, Object> params) {
        return goviewDatasetService.preview(id, params, this.tenantId());
    }

    private Long tenantId() {
        Long tenantId = UserContextHolder.getTenantId();
        // 租户插件关闭时登录态没有租户归属，数据统一落在默认租户
        return tenantId == null ? tenantExtensionProperties.getDefaultTenantId() : tenantId;
    }
}

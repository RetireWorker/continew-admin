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
import cn.dev33.satoken.stp.StpUtil;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import top.continew.admin.common.config.TenantExtensionProperties;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.admin.goview.enums.GoviewCategoryBizTypeEnum;
import top.continew.admin.goview.model.req.GoviewCategoryCreateReq;
import top.continew.admin.goview.model.req.GoviewCategoryUpdateReq;
import top.continew.admin.goview.model.resp.GoviewCategoryNodeResp;
import top.continew.admin.goview.service.GoviewCategoryService;
import top.continew.starter.web.model.R;

import jakarta.validation.Valid;
import java.util.List;

/**
 * GoView 报表与数据集分类管理 API
 *
 * <p>
 * 分类树读取跟随所在页面的列表权限，维护操作使用独立的分类权限码。
 * </p>
 *
 * @author wyf
 * @since 5.0.0
 */
@Tag(name = "GoView 分类管理 API")
@RestController
@RequestMapping("/goview/admin/categories")
@RequiredArgsConstructor
public class GoviewCategoryController {

    private final GoviewCategoryService goviewCategoryService;
    private final TenantExtensionProperties tenantExtensionProperties;

    /**
     * 查询分类树。
     *
     * @param bizType 业务类型
     * @return 分类树
     */
    @Operation(summary = "查询分类树", description = "按业务类型返回完整分类树，读取权限随所在页面列表权限")
    @GetMapping
    public List<GoviewCategoryNodeResp> tree(@RequestParam String bizType) {
        GoviewCategoryBizTypeEnum type = GoviewCategoryBizTypeEnum.ofOrThrow(bizType);
        StpUtil.checkPermission(type.getListPermission());
        return goviewCategoryService.tree(bizType, this.tenantId());
    }

    /**
     * 新增分类。
     *
     * @param req 创建参数
     * @return 统一响应，data 为字符串形式的分类 ID
     */
    @Operation(summary = "新增分类")
    @SaCheckPermission("report:goview:category:create")
    @PostMapping
    public R create(@Valid @RequestBody GoviewCategoryCreateReq req) {
        return R.ok(String.valueOf(goviewCategoryService.create(req, this.tenantId(),
            UserContextHolder.getUserId())));
    }

    /**
     * 修改分类。
     *
     * @param id  分类 ID
     * @param req 修改参数
     */
    @Operation(summary = "修改分类", description = "parentId=0 移动到根分类，为空保持原父分类")
    @SaCheckPermission("report:goview:category:update")
    @PutMapping("/{id}")
    public void update(@PathVariable Long id, @Valid @RequestBody GoviewCategoryUpdateReq req) {
        goviewCategoryService.update(id, req, this.tenantId(), UserContextHolder.getUserId());
    }

    /**
     * 删除分类。
     *
     * @param id 分类 ID
     */
    @Operation(summary = "删除分类", description = "存在子分类或仍被报表/数据集引用时拒绝")
    @SaCheckPermission("report:goview:category:delete")
    @DeleteMapping("/{id}")
    public void delete(@PathVariable Long id) {
        goviewCategoryService.delete(id, this.tenantId(), UserContextHolder.getUserId());
    }

    private Long tenantId() {
        Long tenantId = UserContextHolder.getTenantId();
        // 租户插件关闭时登录态没有租户归属，数据统一落在默认租户
        return tenantId == null ? tenantExtensionProperties.getDefaultTenantId() : tenantId;
    }
}

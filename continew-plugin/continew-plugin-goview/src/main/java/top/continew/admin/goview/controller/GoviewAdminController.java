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
import org.springframework.web.bind.annotation.RestController;
import top.continew.admin.common.config.TenantExtensionProperties;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.admin.goview.auth.GoviewPrincipal;
import top.continew.admin.goview.auth.GoviewScope;
import top.continew.admin.goview.auth.GoviewTokenService;
import top.continew.admin.goview.exception.GoviewException;
import top.continew.admin.goview.model.query.GoviewProjectQuery;
import top.continew.admin.goview.model.req.GoviewLaunchReq;
import top.continew.admin.goview.model.req.GoviewProjectCreateReq;
import top.continew.admin.goview.model.req.GoviewProjectEditReq;
import top.continew.admin.goview.model.req.GoviewProjectUpdateReq;
import top.continew.admin.goview.model.resp.GoviewLaunchResp;
import top.continew.admin.goview.model.resp.GoviewProjectCreateResp;
import top.continew.admin.goview.model.resp.GoviewProjectItemResp;
import top.continew.admin.goview.service.GoviewProjectService;
import top.continew.starter.core.exception.BusinessException;
import top.continew.starter.extension.crud.model.resp.PageResp;
import top.continew.starter.log.annotation.Log;
import top.continew.starter.log.enums.Include;

import jakarta.validation.Valid;
import java.util.List;
import java.util.function.Supplier;

/**
 * GoView 管理 API
 *
 * <p>
 * 供 Admin 宿主页调用，走 Sa-Token 登录态与 {@code report:goview:*} 权限码，响应使用 Admin 统一封装。
 * </p>
 *
 * @author wyf
 * @since 5.0.0
 */
@Tag(name = "GoView 管理 API")
@RestController
@RequestMapping("/goview/admin")
@RequiredArgsConstructor
public class GoviewAdminController {

    private final GoviewProjectService goviewProjectService;
    private final GoviewTokenService goviewTokenService;
    private final TenantExtensionProperties tenantExtensionProperties;

    /**
     * 签发进入 GoView 所需的短时令牌。
     *
     * @param req 启动参数
     * @return 令牌及会话信息
     */
    @Operation(summary = "启动 GoView",
        description = "按模式与数据范围校验 report:goview:design 或 report:goview:view 权限，签发 15 分钟短时令牌")
    // 响应体与请求头含短时令牌，禁止写入 sys_log
    @Log(excludes = {Include.REQUEST_HEADERS, Include.RESPONSE_HEADERS, Include.RESPONSE_BODY})
    @PostMapping("/launch")
    public GoviewLaunchResp launch(@Valid @RequestBody GoviewLaunchReq req) {
        GoviewScope scope = this.resolveScope(req);
        StpUtil.checkPermission(scope.getPermission());
        Long userId = UserContextHolder.getUserId();
        Long tenantId = this.resolveTenantId();
        GoviewPrincipal principal =
            new GoviewPrincipal(userId, tenantId, scope, req.getProjectId());
        if (req.getProjectId() != null) {
            // 项目必须属于当前租户，否则不签发
            this.toBusiness(() -> goviewProjectService.getData(req.getProjectId(), principal));
        }
        return GoviewLaunchResp.builder()
            .token(goviewTokenService.issue(principal))
            .expiresIn(goviewTokenService.getTtlSeconds())
            .tenantId(String.valueOf(tenantId))
            .userId(String.valueOf(userId))
            .mode(req.getMode())
            .projectId(req.getProjectId() == null ? null : String.valueOf(req.getProjectId()))
            .build();
    }

    /**
     * 分页查询当前租户的项目（宿主列表页）。
     *
     * @param query 查询参数
     * @return 分页结果
     */
    @Operation(summary = "分页查询项目", description = "宿主列表页使用")
    @SaCheckPermission("report:goview:list")
    @GetMapping("/projects")
    public PageResp<GoviewProjectItemResp> page(@Valid GoviewProjectQuery query) {
        GoviewPrincipal principal = this.adminPrincipal();
        return PageResp.build(this.toBusiness(() -> goviewProjectService.page(query.getPage(),
            query.getSize(), query.getKeywords(), query.getCategoryId(), principal)));
    }

    /**
     * 新建项目。
     *
     * @param req 创建参数
     * @return 新建项目 ID
     */
    @Operation(summary = "新建项目", description = "宿主侧新建报表，创建后进入设计器")
    @SaCheckPermission("report:goview:create")
    @PostMapping("/projects")
    public GoviewProjectCreateResp create(@Valid @RequestBody GoviewProjectCreateReq req) {
        GoviewPrincipal principal = this.adminPrincipal();
        return this.toBusiness(() -> new GoviewProjectCreateResp(goviewProjectService.create(req,
            principal)));
    }

    /**
     * 修改项目基本信息（含分类）。
     *
     * @param id  项目 ID
     * @param req 修改参数
     */
    @Operation(summary = "修改项目", description = "categoryId=0 清空为未分类，为空不修改分类")
    @SaCheckPermission("report:goview:design")
    @PutMapping("/projects/{id}")
    public void update(@PathVariable Long id, @Valid @RequestBody GoviewProjectUpdateReq req) {
        GoviewProjectEditReq editReq = new GoviewProjectEditReq();
        editReq.setId(id);
        editReq.setProjectName(req.getProjectName());
        editReq.setIndexImage(req.getIndexImage());
        editReq.setRemarks(req.getRemarks());
        editReq.setCategoryId(req.getCategoryId());
        GoviewPrincipal principal = this.adminPrincipal();
        this.toBusiness(() -> {
            goviewProjectService.edit(editReq, principal);
            return null;
        });
    }

    /**
     * 发布项目。
     *
     * @param id 项目 ID
     */
    @Operation(summary = "发布", description = "将草稿快照为已发布内容，发布版本号加一")
    @SaCheckPermission("report:goview:publish")
    @PostMapping("/projects/{id}/publish")
    public void publish(@PathVariable Long id) {
        GoviewPrincipal principal = this.adminPrincipal();
        this.toBusiness(() -> {
            goviewProjectService.publish(id, 1, principal);
            return null;
        });
    }

    /**
     * 取消发布项目。
     *
     * @param id 项目 ID
     */
    @Operation(summary = "取消发布", description = "仅变更发布状态，保留已发布快照")
    @SaCheckPermission("report:goview:publish")
    @PostMapping("/projects/{id}/unpublish")
    public void unpublish(@PathVariable Long id) {
        GoviewPrincipal principal = this.adminPrincipal();
        this.toBusiness(() -> {
            goviewProjectService.publish(id, -1, principal);
            return null;
        });
    }

    /**
     * 删除项目。
     *
     * @param id 项目 ID
     */
    @Operation(summary = "删除项目", description = "宿主侧删除")
    @SaCheckPermission("report:goview:delete")
    @DeleteMapping("/projects/{id}")
    public void delete(@PathVariable Long id) {
        GoviewPrincipal principal = this.adminPrincipal();
        this.toBusiness(() -> {
            goviewProjectService.delete(List.of(id), principal);
            return null;
        });
    }

    private Long resolveTenantId() {
        Long tenantId = UserContextHolder.getTenantId();
        // 租户插件关闭时登录态没有租户归属，数据统一落在默认租户
        return tenantId == null ? tenantExtensionProperties.getDefaultTenantId() : tenantId;
    }

    private GoviewScope resolveScope(GoviewLaunchReq req) {
        String scopeCode = req.getScope() == null ? req.getMode() : req.getScope();
        GoviewScope scope = GoviewScope.of(scopeCode);
        if (scope == null) {
            throw new BusinessException("不支持的权限范围");
        }
        // 设计器只接受可写范围，查看界面只接受只读范围；草稿预览必须走查看界面
        boolean designMode = "design".equals(req.getMode());
        boolean designScope = scope == GoviewScope.DESIGN;
        if (designMode != designScope) {
            throw new BusinessException("权限范围与打开模式不匹配");
        }
        return scope;
    }

    private GoviewPrincipal adminPrincipal() {
        return new GoviewPrincipal(UserContextHolder.getUserId(), this.resolveTenantId(),
            GoviewScope.DESIGN, null);
    }

    // 管理端走 Admin 统一异常处理，GoviewException 需转换为业务异常才能回传提示信息
    private <T> T toBusiness(Supplier<T> supplier) {
        try {
            return supplier.get();
        } catch (GoviewException e) {
            throw new BusinessException(e.getMessage());
        }
    }
}

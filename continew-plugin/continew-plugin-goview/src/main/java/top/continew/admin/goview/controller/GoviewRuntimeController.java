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

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import top.continew.admin.goview.auth.GoviewContextHolder;
import top.continew.admin.goview.auth.GoviewPrincipal;
import top.continew.admin.goview.model.GoViewPageResult;
import top.continew.admin.goview.model.GoViewResult;
import top.continew.admin.goview.model.req.GoviewProjectCreateReq;
import top.continew.admin.goview.model.req.GoviewProjectEditReq;
import top.continew.admin.goview.model.req.GoviewProjectPublishReq;
import top.continew.admin.goview.model.resp.GoviewDatasetOptionResp;
import top.continew.admin.goview.model.resp.GoviewProjectDetailResp;
import top.continew.admin.goview.model.resp.GoviewProjectItemResp;
import top.continew.admin.goview.model.resp.GoviewUploadResp;
import top.continew.admin.goview.service.GoviewDatasetService;
import top.continew.admin.goview.service.GoviewProjectService;
import top.continew.starter.log.annotation.Log;
import top.continew.starter.web.annotation.ExcludeFromGlobalResponse;

import jakarta.validation.Valid;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * GoView 运行时 API
 *
 * <p>
 * 供 GoView 前端（iframe）调用，使用 Goview 短时令牌鉴权；响应形状由 GoView 决定，
 * 不走 Admin 统一响应封装。对外经网关暴露为 {@code /api/goview/runtime/**}。
 * </p>
 *
 * @author wyf
 * @since 5.0.0
 */
// 访问日志会落库请求头与响应体，其中包含 Goview 短时令牌与整份项目内容
@Tag(name = "GoView 运行时 API")
@Log(ignore = true)
@RestController
@RequestMapping("/goview/runtime")
@RequiredArgsConstructor
public class GoviewRuntimeController {

    private static final String PROJECT_ID = "projectId";
    private static final String DEFAULT_PAGE_SIZE = "12";
    private static final String DEFAULT_OPTION_LIMIT = "50";

    private final GoviewProjectService goviewProjectService;
    private final GoviewDatasetService goviewDatasetService;

    /**
     * 分页查询项目列表。
     *
     * @param page     页码
     * @param limit    每页条数
     * @param keywords 项目名称关键词
     * @return 分页结果（count 与 data 平级）
     */
    @Operation(summary = "分页查询项目列表", description = "返回 GoView 信封，count 与 data 平级")
    @ExcludeFromGlobalResponse
    @GetMapping("/project/list")
    public GoViewPageResult<GoviewProjectItemResp> list(
        @RequestParam(defaultValue = "1") long page,
        @RequestParam(defaultValue = DEFAULT_PAGE_SIZE) long limit,
        @RequestParam(required = false) String keywords) {
        GoviewPrincipal principal = GoviewContextHolder.require();
        return GoViewPageResult
            .ok(goviewProjectService.page(page, limit, keywords, null, principal));
    }

    /**
     * 创建项目。
     *
     * @param req 创建参数
     * @return 项目 ID
     */
    @Operation(summary = "创建项目", description = "返回 GoView 信封")
    @ExcludeFromGlobalResponse
    @PostMapping("/project/create")
    public GoViewResult<Map<String, String>> create(
        @Valid @RequestBody GoviewProjectCreateReq req) {
        GoviewPrincipal principal = GoviewContextHolder.require();
        return GoViewResult.ok(Map.of("id", goviewProjectService.create(req, principal)));
    }

    /**
     * 查询项目内容。
     *
     * @param projectId 项目 ID
     * @return 项目详情
     */
    @Operation(summary = "查询项目内容", description = "查看范围返回已发布快照，设计与草稿预览范围返回草稿")
    @ExcludeFromGlobalResponse
    @GetMapping("/project/getData")
    public GoViewResult<GoviewProjectDetailResp> getData(@RequestParam(PROJECT_ID) Long projectId) {
        GoviewPrincipal principal = GoviewContextHolder.require();
        return GoViewResult.ok(goviewProjectService.getData(projectId, principal));
    }

    /**
     * 保存项目内容（草稿）。
     *
     * @param projectId 项目 ID
     * @param content   项目内容
     * @param version   上次读取到的版本，可选
     * @return 空数据
     */
    @Operation(summary = "保存项目内容", description = "仅写入草稿，乐观锁冲突回 409，超过 5MB 回 413")
    @ExcludeFromGlobalResponse
    @PostMapping(value = "/project/save/data", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public GoViewResult<Void> saveData(@RequestParam(PROJECT_ID) Long projectId,
        @RequestParam("content") String content,
        @RequestParam(value = "version", required = false) Long version) {
        GoviewPrincipal principal = GoviewContextHolder.require();
        goviewProjectService.saveData(projectId, content, version, principal);
        return GoViewResult.ok();
    }

    /**
     * 编辑项目基本信息。
     *
     * @param req 编辑参数
     * @return 空数据
     */
    @Operation(summary = "编辑项目", description = "返回 GoView 信封")
    @ExcludeFromGlobalResponse
    @PostMapping("/project/edit")
    public GoViewResult<Void> edit(@Valid @RequestBody GoviewProjectEditReq req) {
        GoviewPrincipal principal = GoviewContextHolder.require();
        goviewProjectService.edit(req, principal);
        return GoViewResult.ok();
    }

    /**
     * 删除项目。
     *
     * @param ids 项目 ID 列表（逗号分隔）
     * @return 空数据
     */
    @Operation(summary = "删除项目", description = "返回 GoView 信封")
    @ExcludeFromGlobalResponse
    @DeleteMapping("/project/delete")
    public GoViewResult<Void> delete(@RequestParam("ids") List<Long> ids) {
        GoviewPrincipal principal = GoviewContextHolder.require();
        goviewProjectService.delete(ids, principal);
        return GoViewResult.ok();
    }

    /**
     * 发布或取消发布项目。
     *
     * @param req 发布参数
     * @return 空数据
     */
    @Operation(summary = "发布或取消发布", description = "state=1 将草稿快照为已发布内容，state=-1 仅取消发布")
    @ExcludeFromGlobalResponse
    @PutMapping("/project/publish")
    public GoViewResult<Void> publish(@Valid @RequestBody GoviewProjectPublishReq req) {
        GoviewPrincipal principal = GoviewContextHolder.require();
        goviewProjectService.publish(req.getId(), req.getState(), principal);
        return GoViewResult.ok();
    }

    /**
     * 上传文件。
     *
     * @param object 上传文件
     * @return 文件名称与访问地址
     * @throws IOException 上传失败
     */
    @Operation(summary = "上传文件", description = "委托系统文件服务，返回 {fileName, fileurl}")
    @ExcludeFromGlobalResponse
    @PostMapping(value = "/project/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public GoViewResult<GoviewUploadResp> upload(@RequestPart("object") MultipartFile object)
        throws IOException {
        return GoViewResult.ok(goviewProjectService.upload(object));
    }

    /**
     * 查询设计器数据集下拉选项。
     *
     * @param keyword 编码或名称关键词
     * @param limit   返回条数上限，默认 50、最大 100
     * @return GoView 信封，{@code data} 为数据集选项
     */
    @Operation(summary = "查询数据集选项", description = "仅 design 令牌可用，返回编码、名称、行数上限与参数定义")
    @ExcludeFromGlobalResponse
    @GetMapping("/dataset/options")
    public GoViewResult<List<GoviewDatasetOptionResp>> datasetOptions(
        @RequestParam(required = false) String keyword,
        @RequestParam(defaultValue = DEFAULT_OPTION_LIMIT) int limit) {
        GoviewPrincipal principal = GoviewContextHolder.require();
        return GoViewResult.ok(goviewDatasetService.listOptions(keyword, limit, principal));
    }

    /**
     * 按编码执行数据集（GET）。
     *
     * @param code   数据集编码
     * @param params 查询参数
     * @return GoView 信封，{@code data} 为数据行
     */
    @Operation(summary = "执行数据集", description = "GET 查询参数按扁平映射传入，返回 GoView 信封")
    @ExcludeFromGlobalResponse
    @GetMapping("/dataset/{code}")
    public GoViewResult<List<Map<String, Object>>> dataset(@PathVariable String code,
        @RequestParam Map<String, String> params) {
        GoviewPrincipal principal = GoviewContextHolder.require();
        Map<String, Object> arguments = new LinkedHashMap<>();
        params.forEach(arguments::put);
        return GoViewResult.ok(goviewDatasetService.executeRuntime(code, arguments, principal));
    }

    /**
     * 按编码执行数据集（POST）。
     *
     * @param code   数据集编码
     * @param params JSON 对象参数
     * @return GoView 信封，{@code data} 为数据行
     */
    @Operation(summary = "执行数据集（POST）", description = "仅接受 JSON 对象参数")
    @ExcludeFromGlobalResponse
    @PostMapping("/dataset/{code}")
    public GoViewResult<List<Map<String, Object>>> datasetPost(@PathVariable String code,
        @RequestBody(required = false) Map<String, Object> params) {
        GoviewPrincipal principal = GoviewContextHolder.require();
        return GoViewResult.ok(goviewDatasetService.executeRuntime(code, params, principal));
    }
}

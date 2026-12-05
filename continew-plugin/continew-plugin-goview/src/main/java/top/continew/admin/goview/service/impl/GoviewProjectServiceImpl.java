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

package top.continew.admin.goview.service.impl;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import top.continew.admin.common.constant.GlobalConstants;
import top.continew.admin.goview.auth.GoviewPrincipal;
import top.continew.admin.goview.auth.GoviewScope;
import top.continew.admin.goview.config.GoviewProperties;
import top.continew.admin.goview.enums.GoviewCategoryBizTypeEnum;
import top.continew.admin.goview.exception.GoviewException;
import top.continew.admin.goview.mapper.GoviewProjectMapper;
import top.continew.admin.goview.model.entity.GoviewProjectDO;
import top.continew.admin.goview.model.req.GoviewProjectCreateReq;
import top.continew.admin.goview.model.req.GoviewProjectEditReq;
import top.continew.admin.goview.model.resp.GoviewProjectDetailResp;
import top.continew.admin.goview.model.resp.GoviewProjectItemResp;
import top.continew.admin.goview.model.resp.GoviewUploadResp;
import top.continew.admin.goview.service.GoviewCategoryService;
import top.continew.admin.goview.service.GoviewProjectService;
import top.continew.admin.system.service.FileService;
import top.continew.starter.storage.domain.model.resp.FileInfo;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;

/**
 * GoView 大屏项目业务实现
 *
 * @author wyf
 * @since 5.0.0
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GoviewProjectServiceImpl implements GoviewProjectService {

    private static final int STATE_UNPUBLISHED = -1;
    private static final int STATE_PUBLISHED = 1;
    /**
     * 每页条数上限
     */
    private static final long MAX_PAGE_SIZE = 200;
    private static final long NOT_DELETED = 0L;
    private static final String UPLOAD_PARENT_PATH = "/goview";
    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter
        .ofPattern("yyyy-MM-dd HH:mm:ss");

    private final GoviewProjectMapper baseMapper;
    private final FileService fileService;
    private final GoviewProperties properties;
    private final GoviewCategoryService goviewCategoryService;

    @Override
    public Page<GoviewProjectItemResp> page(long page, long size, String keywords, Long categoryId,
        GoviewPrincipal principal) {
        long current = Math.max(page, 1);
        long pageSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        String trimmedKeywords = keywords == null ? null : keywords.trim();
        IPage<GoviewProjectDO> result =
            baseMapper.selectProjectPage(new Page<>(current, pageSize), principal
                .tenantId(), trimmedKeywords, categoryId);
        Page<GoviewProjectItemResp> resp = new Page<>(result.getCurrent(), result.getSize(), result
            .getTotal());
        resp.setRecords(result.getRecords().stream().map(this::toItem).toList());
        return resp;
    }

    @Override
    public String create(GoviewProjectCreateReq req, GoviewPrincipal principal) {
        String projectName = req.getProjectName() == null ? "" : req.getProjectName().trim();
        if (projectName.isEmpty()) {
            throw GoviewException.business("项目名称不能为空");
        }
        if (projectName.length() > 100) {
            throw GoviewException.business("项目名称长度不能超过 100 个字符");
        }
        LocalDateTime now = LocalDateTime.now(GlobalConstants.DEFAULT_ZONE_ID);
        GoviewProjectDO project = new GoviewProjectDO();
        project.setTenantId(principal.tenantId());
        project.setProjectName(projectName);
        project.setState(STATE_UNPUBLISHED);
        project.setIndexImage(req.getIndexImage());
        project.setRemarks(req.getRemarks());
        project.setCategoryId(goviewCategoryService.resolveCategoryId(req.getCategoryId(),
            GoviewCategoryBizTypeEnum.REPORT, principal.tenantId()));
        project.setPublishedVersion(0);
        project.setVersion(0);
        project.setCreateUser(principal.userId());
        project.setCreateTime(now);
        project.setDeleted(NOT_DELETED);
        baseMapper.insert(project);
        return String.valueOf(project.getId());
    }

    @Override
    public GoviewProjectDetailResp getData(Long id, GoviewPrincipal principal) {
        GoviewProjectDO project = this.getOwnedProject(id, principal);
        GoviewProjectDetailResp resp = new GoviewProjectDetailResp();
        this.fillItem(resp, project);
        resp.setVersion(project.getVersion());
        resp.setContent(switch (principal.scope()) {
            case VIEW -> project.getPublishedContent();
            case DESIGN, DRAFT -> project.getDraftContent();
        });
        if (principal.scope() == GoviewScope.DRAFT) {
            // 未发布项目 state=-1 会让 GoView 预览页跳过渲染；草稿预览令牌只用于查看当前草稿，
            // 因此不返回发布状态，避免草稿被宿主的发布状态判断拦下。
            resp.setState(null);
        }
        return resp;
    }

    @Override
    public void saveData(Long id, String content, Long version, GoviewPrincipal principal) {
        GoviewProjectDO project = this.getOwnedProject(id, principal);
        this.checkContentSize(content);
        long expectedVersion = version == null ? project.getVersion() : version;
        int updated =
            baseMapper.updateDraft(id, principal.tenantId(), content, expectedVersion, principal
                .userId(), LocalDateTime.now(GlobalConstants.DEFAULT_ZONE_ID));
        if (updated == 0) {
            throw GoviewException.of(409, "项目已被他人修改，请刷新后重试");
        }
    }

    @Override
    public void edit(GoviewProjectEditReq req, GoviewPrincipal principal) {
        this.getOwnedProject(req.getId(), principal);
        Long categoryId = req.getCategoryId() == null ? null : req.getCategoryId() == 0
            ? 0L
            : goviewCategoryService.resolveCategoryId(req.getCategoryId(),
                GoviewCategoryBizTypeEnum.REPORT, principal.tenantId());
        baseMapper.updateInfo(req.getId(), principal.tenantId(), req.getProjectName(), req
            .getIndexImage(), req.getRemarks(), categoryId, principal.userId(),
            LocalDateTime
                .now(GlobalConstants.DEFAULT_ZONE_ID));
    }

    @Override
    public void delete(List<Long> ids, GoviewPrincipal principal) {
        if (ids == null || ids.isEmpty()) {
            throw GoviewException.business("请选择要删除的项目");
        }
        for (Long id : ids) {
            this.checkProjectScope(id, principal);
        }
        List<Long> distinctIds = ids.stream().distinct().toList();
        int deleted = baseMapper.deleteByIds(distinctIds, principal.tenantId(), principal.userId(),
            LocalDateTime
                .now(GlobalConstants.DEFAULT_ZONE_ID));
        if (deleted != distinctIds.size()) {
            log.warn("GoView 批量删除包含不存在或跨租户的项目：tenantId={}, ids={}", principal.tenantId(), ids);
            throw GoviewException.of(404, "部分项目不存在");
        }
    }

    @Override
    public void publish(Long id, Integer state, GoviewPrincipal principal) {
        boolean publish = Objects.equals(state, STATE_PUBLISHED);
        if (!publish && !Objects.equals(state, STATE_UNPUBLISHED)) {
            throw GoviewException.business("发布状态不合法");
        }
        this.getOwnedProject(id, principal);
        LocalDateTime now = LocalDateTime.now(GlobalConstants.DEFAULT_ZONE_ID);
        if (publish) {
            baseMapper.publishDraft(id, principal.tenantId(), STATE_PUBLISHED, principal.userId(),
                now);
        } else {
            baseMapper.updateState(id, principal.tenantId(), STATE_UNPUBLISHED, principal.userId(),
                now);
        }
    }

    @Override
    public GoviewUploadResp upload(MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            throw GoviewException.business("上传文件不能为空");
        }
        FileInfo fileInfo = fileService.upload(file, UPLOAD_PARENT_PATH);
        String fileUrl = fileInfo.getUrl() == null || fileInfo.getUrl().isBlank() ? fileService
            .resolveUrl(fileInfo.getPath()) : fileInfo.getUrl();
        return new GoviewUploadResp(file.getOriginalFilename(), fileUrl);
    }

    private GoviewProjectDO getOwnedProject(Long id, GoviewPrincipal principal) {
        this.checkProjectScope(id, principal);
        GoviewProjectDO project = baseMapper.selectProject(id, principal.tenantId());
        if (project == null) {
            log.warn("GoView 项目不存在或不属于当前租户：projectId={}, tenantId={}", id, principal.tenantId());
            throw GoviewException.of(404, "项目不存在");
        }
        return project;
    }

    private void checkProjectScope(Long id, GoviewPrincipal principal) {
        if (id == null || !principal.allows(id)) {
            log.warn("GoView 令牌未绑定该项目，拒绝访问：projectId={}, tenantId={}", id, principal.tenantId());
            throw GoviewException.of(403, "无权访问该项目");
        }
    }

    private void checkContentSize(String content) {
        if (content == null) {
            return;
        }
        long maxBytes = properties.getContentMaxSize().toBytes();
        if (content.length() > maxBytes
            || content.getBytes(StandardCharsets.UTF_8).length > maxBytes) {
            throw GoviewException.of(413, "项目内容超过 %d MB 上限".formatted(maxBytes / (1024 * 1024)));
        }
    }

    private GoviewProjectItemResp toItem(GoviewProjectDO project) {
        GoviewProjectItemResp resp = new GoviewProjectItemResp();
        this.fillItem(resp, project);
        return resp;
    }

    private void fillItem(GoviewProjectItemResp resp, GoviewProjectDO project) {
        resp.setId(String.valueOf(project.getId()));
        resp.setCategoryId(project.getCategoryId() == null
            ? null
            : String.valueOf(project.getCategoryId()));
        resp.setProjectName(project.getProjectName());
        resp.setState(project.getState());
        resp.setIndexImage(project.getIndexImage());
        resp.setRemarks(project.getRemarks());
        resp.setPublishedVersion(project.getPublishedVersion());
        resp.setCreateUserId(String.valueOf(project.getCreateUser()));
        resp.setCreateTime(this.format(project.getCreateTime()));
        resp.setUpdateTime(this.format(project.getUpdateTime()));
    }

    private String format(LocalDateTime time) {
        return time == null ? null : DATE_TIME_FORMATTER.format(time);
    }
}

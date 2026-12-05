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

package top.continew.admin.goview.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import top.continew.admin.goview.auth.GoviewPrincipal;
import top.continew.admin.goview.auth.GoviewScope;
import top.continew.admin.goview.config.GoviewProperties;
import top.continew.admin.goview.exception.GoviewException;
import top.continew.admin.goview.mapper.GoviewProjectMapper;
import top.continew.admin.goview.model.entity.GoviewProjectDO;
import top.continew.admin.goview.model.resp.GoviewProjectDetailResp;
import top.continew.admin.goview.model.resp.GoviewProjectItemResp;
import top.continew.admin.goview.service.impl.GoviewProjectServiceImpl;
import top.continew.admin.system.service.FileService;

import java.time.LocalDateTime;
import java.util.List;

/**
 * GoView 项目业务测试。
 *
 * <p>覆盖发布快照与草稿的读取范围、乐观锁冲突、内容大小上限、租户与项目归属校验。</p>
 *
 * @author wyf
 * @since 5.0.0
 */
class GoviewProjectServiceTest {

    private static final long TENANT_ID = 1L;
    private static final long OTHER_TENANT_ID = 2L;
    private static final long USER_ID = 1001L;
    private static final long PROJECT_ID = 10L;

    private GoviewProjectMapper baseMapper;
    private FileService fileService;
    private GoviewCategoryService categoryService;

    private GoviewProjectServiceImpl service;
    private GoviewProjectDO project;

    @BeforeEach
    void setUp() {
        baseMapper = mock(GoviewProjectMapper.class);
        fileService = mock(FileService.class);
        categoryService = mock(GoviewCategoryService.class);
        service = new GoviewProjectServiceImpl(baseMapper, fileService, new GoviewProperties(),
            categoryService);
        project = new GoviewProjectDO();
        project.setId(PROJECT_ID);
        project.setTenantId(TENANT_ID);
        project.setProjectName("销售大屏");
        project.setState(1);
        project.setVersion(3);
        project.setPublishedVersion(1);
        project.setDraftContent("{\"draft\":true}");
        project.setPublishedContent("{\"published\":true}");
        project.setCreateUser(USER_ID);
        project.setCreateTime(LocalDateTime.of(2026, 12, 4, 10, 0));
    }

    @Test
    void designScopeReadsDraft() {
        when(baseMapper.selectProject(PROJECT_ID, TENANT_ID)).thenReturn(project);

        GoviewProjectDetailResp resp = service.getData(PROJECT_ID, principal(TENANT_ID,
            GoviewScope.DESIGN));

        assertEquals("{\"draft\":true}", resp.getContent());
        assertEquals(3, resp.getVersion());
        assertEquals(1, resp.getPublishedVersion());
    }

    @Test
    void viewScopeReadsPublishedSnapshotOnly() {
        when(baseMapper.selectProject(PROJECT_ID, TENANT_ID)).thenReturn(project);

        GoviewProjectDetailResp resp = service.getData(PROJECT_ID, principal(TENANT_ID,
            GoviewScope.VIEW));

        assertEquals("{\"published\":true}", resp.getContent());
        assertEquals("10", resp.getId());
        assertEquals("2026-12-04 10:00:00", resp.getCreateTime());
    }

    @Test
    void draftPreviewReadsDraftWithoutPublishGate() {
        project.setState(-1);
        when(baseMapper.selectProject(PROJECT_ID, TENANT_ID)).thenReturn(project);

        GoviewProjectDetailResp resp = service.getData(PROJECT_ID, principal(TENANT_ID,
            GoviewScope.DRAFT));

        assertEquals("{\"draft\":true}", resp.getContent());
        assertEquals(3, resp.getVersion());
        // GoView 预览页以 state=-1 判定未发布并跳过渲染，草稿预览不能携带该状态
        assertNull(resp.getState());
    }

    @Test
    void staleVersionIsRejectedAsConflict() {
        when(baseMapper.selectProject(PROJECT_ID, TENANT_ID)).thenReturn(project);
        when(baseMapper.updateDraft(eq(PROJECT_ID), eq(TENANT_ID), anyString(), eq(3L), anyLong(),
            any())).thenReturn(0);

        GoviewException e = assertThrows(GoviewException.class, () -> service.saveData(PROJECT_ID,
            "{}", 3L, principal(TENANT_ID, GoviewScope.DESIGN)));

        assertEquals(409, e.getHttpStatus());
        verify(baseMapper).updateDraft(eq(PROJECT_ID), eq(TENANT_ID), eq("{}"), eq(3L), eq(USER_ID),
            any());
    }

    @Test
    void contentOverLimitIsRejectedBeforeWriting() {
        when(baseMapper.selectProject(PROJECT_ID, TENANT_ID)).thenReturn(project);
        String content = "a".repeat(5 * 1024 * 1024 + 1);

        GoviewException e = assertThrows(GoviewException.class, () -> service.saveData(PROJECT_ID,
            content, null, principal(TENANT_ID, GoviewScope.DESIGN)));

        assertEquals(413, e.getHttpStatus());
        verify(baseMapper, never()).updateDraft(anyLong(), anyLong(), anyString(), any(), anyLong(),
            any());
    }

    @Test
    void contentAtLimitIsAccepted() {
        when(baseMapper.selectProject(PROJECT_ID, TENANT_ID)).thenReturn(project);
        when(baseMapper.updateDraft(eq(PROJECT_ID), eq(TENANT_ID), anyString(), eq(3L), anyLong(),
            any())).thenReturn(1);

        service.saveData(PROJECT_ID, "a".repeat(5 * 1024 * 1024), 3L, principal(TENANT_ID,
            GoviewScope.DESIGN));

        verify(baseMapper).updateDraft(eq(PROJECT_ID), eq(TENANT_ID), anyString(), eq(3L),
            eq(USER_ID),
            any());
    }

    @Test
    void multibyteContentIsMeasuredInBytes() {
        when(baseMapper.selectProject(PROJECT_ID, TENANT_ID)).thenReturn(project);
        String content = "中".repeat(2 * 1024 * 1024);

        GoviewException e = assertThrows(GoviewException.class, () -> service.saveData(PROJECT_ID,
            content, null, principal(TENANT_ID, GoviewScope.DESIGN)));

        assertEquals(413, e.getHttpStatus());
    }

    @Test
    void otherTenantProjectIsNotFound() {
        when(baseMapper.selectProject(PROJECT_ID, OTHER_TENANT_ID)).thenReturn(null);

        GoviewException e = assertThrows(GoviewException.class, () -> service.getData(PROJECT_ID,
            principal(OTHER_TENANT_ID, GoviewScope.DESIGN)));

        assertEquals(404, e.getHttpStatus());
    }

    @Test
    void tokenBoundToOtherProjectIsForbidden() {
        GoviewException e = assertThrows(GoviewException.class, () -> service.getData(PROJECT_ID,
            new GoviewPrincipal(USER_ID, TENANT_ID, GoviewScope.DESIGN, 99L)));

        assertEquals(403, e.getHttpStatus());
        verify(baseMapper, never()).selectProject(anyLong(), anyLong());
    }

    @Test
    void publishSnapshotsDraft() {
        when(baseMapper.selectProject(PROJECT_ID, TENANT_ID)).thenReturn(project);

        service.publish(PROJECT_ID, 1, principal(TENANT_ID, GoviewScope.DESIGN));

        verify(baseMapper).publishDraft(eq(PROJECT_ID), eq(TENANT_ID), eq(1), eq(USER_ID), any());
        verify(baseMapper, never()).updateState(anyLong(), anyLong(), anyInt(), anyLong(), any());
    }

    @Test
    void unpublishOnlyChangesState() {
        when(baseMapper.selectProject(PROJECT_ID, TENANT_ID)).thenReturn(project);

        service.publish(PROJECT_ID, -1, principal(TENANT_ID, GoviewScope.DESIGN));

        verify(baseMapper).updateState(eq(PROJECT_ID), eq(TENANT_ID), eq(-1), eq(USER_ID), any());
        verify(baseMapper, never()).publishDraft(anyLong(), anyLong(), anyInt(), anyLong(), any());
    }

    @Test
    void illegalPublishStateIsRejected() {
        GoviewException e = assertThrows(GoviewException.class, () -> service.publish(PROJECT_ID, 0,
            principal(TENANT_ID, GoviewScope.DESIGN)));

        assertEquals(500, e.getCode());
        assertEquals(200, e.getHttpStatus());
    }

    @Test
    void pageIsScopedToTokenTenantAndKeepsCount() {
        Page<GoviewProjectDO> result = new Page<>(2, 12, 37);
        result.setRecords(List.of(project));
        when(baseMapper.selectProjectPage(any(), eq(TENANT_ID), isNull(), isNull()))
            .thenReturn(result);

        Page<GoviewProjectItemResp> page = service.page(0, 1000, null, null,
            principal(TENANT_ID, GoviewScope.VIEW));

        ArgumentCaptor<IPage<GoviewProjectDO>> captor = ArgumentCaptor.captor();
        verify(baseMapper).selectProjectPage(captor.capture(), eq(TENANT_ID), isNull(), isNull());
        assertEquals(1, captor.getValue().getCurrent());
        assertEquals(200, captor.getValue().getSize());
        assertEquals(37, page.getTotal());
        assertEquals("销售大屏", page.getRecords().get(0).getProjectName());
        assertEquals(1, page.getRecords().get(0).getPublishedVersion());
    }

    private GoviewPrincipal principal(long tenantId, GoviewScope scope) {
        return new GoviewPrincipal(USER_ID, tenantId, scope, null);
    }
}

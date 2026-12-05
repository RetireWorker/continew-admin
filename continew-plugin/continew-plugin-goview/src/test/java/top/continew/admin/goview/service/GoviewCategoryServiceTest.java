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

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import top.continew.admin.goview.enums.GoviewCategoryBizTypeEnum;
import top.continew.admin.goview.exception.GoviewException;
import top.continew.admin.goview.mapper.GoviewCategoryMapper;
import top.continew.admin.goview.mapper.GoviewDatasetMapper;
import top.continew.admin.goview.mapper.GoviewProjectMapper;
import top.continew.admin.goview.model.entity.GoviewCategoryDO;
import top.continew.admin.goview.model.req.GoviewCategoryCreateReq;
import top.continew.admin.goview.model.req.GoviewCategoryUpdateReq;
import top.continew.admin.goview.model.resp.GoviewCategoryNodeResp;
import top.continew.admin.goview.service.impl.GoviewCategoryServiceImpl;

import java.util.List;

/**
 * GoView 分类业务测试
 *
 * <p>
 * 覆盖树组装、同级重名、移动防环、删除保护与跨租户不可见。
 * </p>
 *
 * @author wyf
 * @since 5.0.0
 */
class GoviewCategoryServiceTest {

    private static final long TENANT_ID = 0L;
    private static final long OTHER_TENANT_ID = 9L;
    private static final long USER_ID = 1L;
    private static final long ROOT_ID = 1L;
    private static final long CHILD_ID = 2L;
    private static final long GRANDCHILD_ID = 3L;

    private GoviewCategoryMapper baseMapper;
    private GoviewProjectMapper projectMapper;
    private GoviewDatasetMapper datasetMapper;
    private GoviewCategoryServiceImpl service;

    @BeforeEach
    void setUp() {
        baseMapper = mock(GoviewCategoryMapper.class);
        projectMapper = mock(GoviewProjectMapper.class);
        datasetMapper = mock(GoviewDatasetMapper.class);
        service = new GoviewCategoryServiceImpl(baseMapper, projectMapper, datasetMapper);
    }

    @Test
    void treeShouldNestChildrenAndKeepSortOrder() {
        GoviewCategoryDO root = category(ROOT_ID, GoviewCategoryBizTypeEnum.REPORT, 0L, "销售", 2);
        GoviewCategoryDO child =
            category(CHILD_ID, GoviewCategoryBizTypeEnum.REPORT, ROOT_ID, "华东", 1);
        GoviewCategoryDO sibling =
            category(GRANDCHILD_ID, GoviewCategoryBizTypeEnum.REPORT, 0L, "财务", 1);
        when(baseMapper.selectByBizType(TENANT_ID, "report"))
            .thenReturn(List.of(root, child, sibling));

        List<GoviewCategoryNodeResp> tree = service.tree("report", TENANT_ID);

        assertThat(tree).extracting(GoviewCategoryNodeResp::getName).containsExactly("财务", "销售");
        assertThat(tree.get(1).getChildren()).extracting(GoviewCategoryNodeResp::getName)
            .containsExactly("华东");
        assertThat(tree.get(1).getChildren().get(0).getParentId()).isEqualTo(String
            .valueOf(ROOT_ID));
        assertThat(tree.get(0).getBizType()).isEqualTo("report");
    }

    @Test
    void createShouldNormalizeFieldsAndInsert() {
        when(baseMapper.selectByIdAndTenant(ROOT_ID, TENANT_ID))
            .thenReturn(category(ROOT_ID, GoviewCategoryBizTypeEnum.REPORT, 0L, "销售", 0));
        when(baseMapper.countByName(TENANT_ID, "report", ROOT_ID, "华东", null)).thenReturn(0L);
        when(baseMapper.insert(any(GoviewCategoryDO.class))).thenAnswer(invocation -> {
            GoviewCategoryDO category = invocation.getArgument(0);
            category.setId(CHILD_ID);
            return 1;
        });
        GoviewCategoryCreateReq req = new GoviewCategoryCreateReq();
        req.setBizType("report");
        req.setParentId(ROOT_ID);
        req.setName("  华东  ");
        req.setSort(5);

        Long id = service.create(req, TENANT_ID, USER_ID);

        assertThat(id).isEqualTo(CHILD_ID);
        ArgumentCaptor<GoviewCategoryDO> captor = ArgumentCaptor.forClass(GoviewCategoryDO.class);
        verify(baseMapper).insert(captor.capture());
        assertThat(captor.getValue().getName()).isEqualTo("华东");
        assertThat(captor.getValue().getParentId()).isEqualTo(ROOT_ID);
        assertThat(captor.getValue().getSort()).isEqualTo(5);
        assertThat(captor.getValue().getTenantId()).isEqualTo(TENANT_ID);
        assertThat(captor.getValue().getBizType()).isEqualTo(GoviewCategoryBizTypeEnum.REPORT);
    }

    @Test
    void createShouldRejectDuplicateSiblingName() {
        when(baseMapper.countByName(TENANT_ID, "report", 0L, "销售", null)).thenReturn(1L);
        GoviewCategoryCreateReq req = new GoviewCategoryCreateReq();
        req.setBizType("report");
        req.setName("销售");

        GoviewException exception =
            assertThrows(GoviewException.class, () -> service.create(req, TENANT_ID, USER_ID));

        assertThat(exception.getHttpStatus()).isEqualTo(409);
        verify(baseMapper, never()).insert(any(GoviewCategoryDO.class));
    }

    @Test
    void createShouldRejectMissingParent() {
        when(baseMapper.selectByIdAndTenant(ROOT_ID, TENANT_ID)).thenReturn(null);
        GoviewCategoryCreateReq req = new GoviewCategoryCreateReq();
        req.setBizType("report");
        req.setParentId(ROOT_ID);
        req.setName("华东");

        GoviewException exception =
            assertThrows(GoviewException.class, () -> service.create(req, TENANT_ID, USER_ID));

        assertThat(exception.getHttpStatus()).isEqualTo(404);
    }

    @Test
    void createShouldRejectParentOfAnotherBizType() {
        when(baseMapper.selectByIdAndTenant(ROOT_ID, TENANT_ID))
            .thenReturn(category(ROOT_ID, GoviewCategoryBizTypeEnum.DATASET, 0L, "销售", 0));
        GoviewCategoryCreateReq req = new GoviewCategoryCreateReq();
        req.setBizType("report");
        req.setParentId(ROOT_ID);
        req.setName("华东");

        GoviewException exception =
            assertThrows(GoviewException.class, () -> service.create(req, TENANT_ID, USER_ID));

        assertThat(exception.getHttpStatus()).isEqualTo(404);
    }

    @Test
    void updateShouldRejectMovingUnderItself() {
        GoviewCategoryDO category =
            category(ROOT_ID, GoviewCategoryBizTypeEnum.REPORT, 0L, "销售", 0);
        when(baseMapper.selectByIdAndTenant(ROOT_ID, TENANT_ID)).thenReturn(category);
        when(baseMapper.selectByBizType(TENANT_ID, "report")).thenReturn(List.of(category));
        GoviewCategoryUpdateReq req = new GoviewCategoryUpdateReq();
        req.setName("销售");
        req.setParentId(ROOT_ID);

        GoviewException exception = assertThrows(GoviewException.class,
            () -> service.update(ROOT_ID, req, TENANT_ID, USER_ID));

        assertThat(exception.getHttpStatus()).isEqualTo(409);
        verify(baseMapper, never()).updateInfo(anyLong(), anyLong(), anyLong(), anyString(),
            anyInt(), anyLong(), any());
    }

    @Test
    void updateShouldRejectMovingUnderDescendant() {
        GoviewCategoryDO root =
            category(ROOT_ID, GoviewCategoryBizTypeEnum.REPORT, 0L, "销售", 0);
        GoviewCategoryDO child =
            category(CHILD_ID, GoviewCategoryBizTypeEnum.REPORT, ROOT_ID, "华东", 0);
        when(baseMapper.selectByIdAndTenant(ROOT_ID, TENANT_ID)).thenReturn(root);
        when(baseMapper.selectByBizType(TENANT_ID, "report")).thenReturn(List.of(root, child));
        GoviewCategoryUpdateReq req = new GoviewCategoryUpdateReq();
        req.setName("销售");
        req.setParentId(CHILD_ID);

        GoviewException exception = assertThrows(GoviewException.class,
            () -> service.update(ROOT_ID, req, TENANT_ID, USER_ID));

        assertThat(exception.getHttpStatus()).isEqualTo(409);
        assertThat(exception.getMessage()).contains("子分类");
    }

    @Test
    void updateShouldPersistMoveToRoot() {
        GoviewCategoryDO child =
            category(CHILD_ID, GoviewCategoryBizTypeEnum.REPORT, ROOT_ID, "华东", 0);
        when(baseMapper.selectByIdAndTenant(CHILD_ID, TENANT_ID)).thenReturn(child);
        when(baseMapper.selectByBizType(TENANT_ID, "report")).thenReturn(List.of(child));
        when(baseMapper.countByName(TENANT_ID, "report", 0L, "华东", CHILD_ID)).thenReturn(0L);
        when(baseMapper.updateInfo(eq(CHILD_ID), eq(TENANT_ID), eq(0L), eq("华东"), eq(3),
            eq(USER_ID), any())).thenReturn(1);
        GoviewCategoryUpdateReq req = new GoviewCategoryUpdateReq();
        req.setName("华东");
        req.setParentId(0L);
        req.setSort(3);

        service.update(CHILD_ID, req, TENANT_ID, USER_ID);

        verify(baseMapper).updateInfo(eq(CHILD_ID), eq(TENANT_ID), eq(0L), eq("华东"), eq(3),
            eq(USER_ID), any());
    }

    @Test
    void deleteShouldRejectWhenChildrenExist() {
        when(baseMapper.selectByIdAndTenant(ROOT_ID, TENANT_ID))
            .thenReturn(category(ROOT_ID, GoviewCategoryBizTypeEnum.REPORT, 0L, "销售", 0));
        when(baseMapper.countByParent(TENANT_ID, ROOT_ID)).thenReturn(1L);

        GoviewException exception = assertThrows(GoviewException.class,
            () -> service.delete(ROOT_ID, TENANT_ID, USER_ID));

        assertThat(exception.getHttpStatus()).isEqualTo(409);
        assertThat(exception.getMessage()).contains("子分类");
        verify(baseMapper, never()).markDeleted(anyLong(), anyLong(), anyLong(), any());
    }

    @Test
    void deleteShouldRejectWhenProjectsStillReference() {
        when(baseMapper.selectByIdAndTenant(ROOT_ID, TENANT_ID))
            .thenReturn(category(ROOT_ID, GoviewCategoryBizTypeEnum.REPORT, 0L, "销售", 0));
        when(baseMapper.countByParent(TENANT_ID, ROOT_ID)).thenReturn(0L);
        when(projectMapper.countByCategory(TENANT_ID, ROOT_ID)).thenReturn(2L);

        GoviewException exception = assertThrows(GoviewException.class,
            () -> service.delete(ROOT_ID, TENANT_ID, USER_ID));

        assertThat(exception.getHttpStatus()).isEqualTo(409);
        assertThat(exception.getMessage()).contains("报表");
        verify(datasetMapper, never()).countByCategory(anyLong(), anyLong());
    }

    @Test
    void deleteShouldRejectWhenDatasetsStillReference() {
        when(baseMapper.selectByIdAndTenant(ROOT_ID, TENANT_ID))
            .thenReturn(category(ROOT_ID, GoviewCategoryBizTypeEnum.DATASET, 0L, "销售", 0));
        when(baseMapper.countByParent(TENANT_ID, ROOT_ID)).thenReturn(0L);
        when(datasetMapper.countByCategory(TENANT_ID, ROOT_ID)).thenReturn(1L);

        GoviewException exception = assertThrows(GoviewException.class,
            () -> service.delete(ROOT_ID, TENANT_ID, USER_ID));

        assertThat(exception.getHttpStatus()).isEqualTo(409);
        assertThat(exception.getMessage()).contains("数据集");
    }

    @Test
    void deleteShouldMarkUnusedCategoryDeleted() {
        when(baseMapper.selectByIdAndTenant(ROOT_ID, TENANT_ID))
            .thenReturn(category(ROOT_ID, GoviewCategoryBizTypeEnum.REPORT, 0L, "销售", 0));
        when(baseMapper.countByParent(TENANT_ID, ROOT_ID)).thenReturn(0L);
        when(projectMapper.countByCategory(TENANT_ID, ROOT_ID)).thenReturn(0L);
        when(baseMapper.markDeleted(eq(ROOT_ID), eq(TENANT_ID), eq(USER_ID), any())).thenReturn(1);

        service.delete(ROOT_ID, TENANT_ID, USER_ID);

        verify(baseMapper).markDeleted(eq(ROOT_ID), eq(TENANT_ID), eq(USER_ID), any());
    }

    @Test
    void crossTenantCategoryIsNotFound() {
        when(baseMapper.selectByIdAndTenant(ROOT_ID, OTHER_TENANT_ID)).thenReturn(null);

        GoviewException exception = assertThrows(GoviewException.class,
            () -> service.delete(ROOT_ID, OTHER_TENANT_ID, USER_ID));

        assertThat(exception.getHttpStatus()).isEqualTo(404);
        verify(baseMapper, never()).countByParent(anyLong(), anyLong());
    }

    @Test
    void resolveCategoryIdShouldTreatZeroAsUncategorized() {
        assertThat(service.resolveCategoryId(0L, GoviewCategoryBizTypeEnum.REPORT, TENANT_ID))
            .isNull();
        assertThat(service.resolveCategoryId(null, GoviewCategoryBizTypeEnum.REPORT, TENANT_ID))
            .isNull();
        verify(baseMapper, never()).selectByIdAndTenant(anyLong(), anyLong());
    }

    @Test
    void resolveCategoryIdShouldRejectWrongBizType() {
        when(baseMapper.selectByIdAndTenant(ROOT_ID, TENANT_ID))
            .thenReturn(category(ROOT_ID, GoviewCategoryBizTypeEnum.DATASET, 0L, "销售", 0));

        GoviewException exception = assertThrows(GoviewException.class,
            () -> service.resolveCategoryId(ROOT_ID, GoviewCategoryBizTypeEnum.REPORT, TENANT_ID));

        assertThat(exception.getHttpStatus()).isEqualTo(404);
    }

    private GoviewCategoryDO category(Long id, GoviewCategoryBizTypeEnum bizType, Long parentId,
        String name, Integer sort) {
        GoviewCategoryDO category = new GoviewCategoryDO();
        category.setId(id);
        category.setTenantId(TENANT_ID);
        category.setBizType(bizType);
        category.setParentId(parentId);
        category.setName(name);
        category.setSort(sort);
        return category;
    }
}

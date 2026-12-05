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

package top.continew.admin.it.goview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;
import top.continew.admin.goview.auth.GoviewPrincipal;
import top.continew.admin.goview.auth.GoviewScope;
import top.continew.admin.goview.exception.GoviewException;
import top.continew.admin.goview.model.query.GoviewDatasetQuery;
import top.continew.admin.goview.model.req.GoviewCategoryCreateReq;
import top.continew.admin.goview.model.req.GoviewCategoryUpdateReq;
import top.continew.admin.goview.model.req.GoviewProjectCreateReq;
import top.continew.admin.goview.model.req.GoviewProjectEditReq;
import top.continew.admin.goview.model.resp.GoviewCategoryNodeResp;
import top.continew.admin.goview.model.resp.GoviewDatasetResp;
import top.continew.admin.goview.model.resp.GoviewProjectItemResp;
import top.continew.admin.goview.service.GoviewCategoryService;
import top.continew.admin.goview.service.GoviewDatasetService;
import top.continew.admin.goview.service.GoviewProjectService;
import top.continew.admin.it.BaseIntegrationTest;
import top.continew.starter.extension.tenant.util.TenantUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * GoView 报表与数据集分类集成测试（L2）
 *
 * <p>
 * 覆盖真实 MySQL 下的分类树、同级重名、移动防环、删除保护、含子孙过滤与租户隔离。
 * </p>
 *
 * @author wyf
 * @since 5.0.0
 */
@Testcontainers(disabledWithoutDocker = true)
class GoviewCategoryIntegrationTest extends BaseIntegrationTest {

    private static final Long TENANT_ID = 0L;
    private static final Long OTHER_TENANT_ID = 9L;
    private static final Long USER_ID = 1L;
    private static final Long DATASOURCE_ID = 1L;

    @Autowired
    private GoviewCategoryService categoryService;

    @Autowired
    private GoviewProjectService projectService;

    @Autowired
    private GoviewDatasetService datasetService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final List<Long> categoryIds = new ArrayList<>();
    private final List<Long> projectIds = new ArrayList<>();
    private final List<Long> datasetIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        datasetIds
            .forEach(id -> jdbcTemplate.update("DELETE FROM goview_dataset WHERE id = ?", id));
        projectIds
            .forEach(id -> jdbcTemplate.update("DELETE FROM goview_project WHERE id = ?", id));
        categoryIds
            .forEach(id -> jdbcTemplate.update("DELETE FROM goview_category WHERE id = ?", id));
    }

    @Test
    void shouldRegisterCategoryPermissionMenus() {
        List<String> permissions = jdbcTemplate.queryForList(
            "SELECT permission FROM sys_menu WHERE id IN (9014, 9015, 9016) "
                + "AND parent_id = 9010 AND type = 3 ORDER BY id",
            String.class);

        assertThat(permissions).containsExactly("report:goview:category:create",
            "report:goview:category:update", "report:goview:category:delete");
    }

    @Test
    void shouldCreateUpdateMoveAndDeleteCategory() {
        Long root = this.createCategory(TENANT_ID, "report", 0L, "销售分析");
        Long child = this.createCategory(TENANT_ID, "report", root, "华东");
        Long grandchild = this.createCategory(TENANT_ID, "report", child, "上海");

        GoviewCategoryUpdateReq update = new GoviewCategoryUpdateReq();
        update.setName("华东区");
        update.setSort(7);
        this.execute(TENANT_ID,
            () -> categoryService.update(child, update, TENANT_ID, USER_ID));
        List<GoviewCategoryNodeResp> tree = this.tree(TENANT_ID, "report");
        GoviewCategoryNodeResp childNode = tree.get(0).getChildren().get(0);
        assertThat(childNode.getName()).isEqualTo("华东区");
        assertThat(childNode.getSort()).isEqualTo(7);
        assertThat(childNode.getChildren()).extracting(GoviewCategoryNodeResp::getName)
            .containsExactly("上海");

        GoviewCategoryUpdateReq move = new GoviewCategoryUpdateReq();
        move.setParentId(0L);
        this.execute(TENANT_ID,
            () -> categoryService.update(grandchild, move, TENANT_ID, USER_ID));
        tree = this.tree(TENANT_ID, "report");
        assertThat(tree).extracting(GoviewCategoryNodeResp::getName)
            .containsExactly("销售分析", "上海");
        assertThat(tree.get(1).getParentId()).isEqualTo("0");

        this.execute(TENANT_ID, () -> categoryService.delete(grandchild, TENANT_ID, USER_ID));
        tree = this.tree(TENANT_ID, "report");
        assertThat(tree).extracting(GoviewCategoryNodeResp::getName).containsExactly("销售分析");
    }

    @Test
    void shouldRejectDuplicateNameUnderSameParent() {
        Long root = this.createCategory(TENANT_ID, "report", 0L, "销售分析");
        this.createCategory(TENANT_ID, "report", root, "华东");
        GoviewCategoryCreateReq duplicate = new GoviewCategoryCreateReq();
        duplicate.setBizType("report");
        duplicate.setParentId(root);
        duplicate.setName("华东");

        GoviewException exception = catchThrowableOfType(
            () -> this.execute(TENANT_ID,
                () -> categoryService.create(duplicate, TENANT_ID, USER_ID)),
            GoviewException.class);

        assertThat(exception).isNotNull();
        assertThat(exception.getHttpStatus()).isEqualTo(409);
    }

    @Test
    void shouldAllowSameNameUnderDifferentParentsAndBizTypes() {
        Long reportRoot = this.createCategory(TENANT_ID, "report", 0L, "销售分析");
        Long reportOther = this.createCategory(TENANT_ID, "report", 0L, "财务分析");
        this.createCategory(TENANT_ID, "report", reportRoot, "华东");
        this.createCategory(TENANT_ID, "report", reportOther, "华东");
        this.createCategory(TENANT_ID, "dataset", 0L, "华东");
    }

    @Test
    void shouldRejectMovingCategoryUnderItselfOrDescendant() {
        Long root = this.createCategory(TENANT_ID, "report", 0L, "销售分析");
        Long child = this.createCategory(TENANT_ID, "report", root, "华东");
        Long grandchild = this.createCategory(TENANT_ID, "report", child, "上海");

        GoviewCategoryUpdateReq toSelf = new GoviewCategoryUpdateReq();
        toSelf.setParentId(root);
        GoviewException selfError = catchThrowableOfType(
            () -> this.execute(TENANT_ID,
                () -> categoryService.update(root, toSelf, TENANT_ID, USER_ID)),
            GoviewException.class);
        assertThat(selfError).isNotNull();
        assertThat(selfError.getHttpStatus()).isEqualTo(409);

        GoviewCategoryUpdateReq toGrandchild = new GoviewCategoryUpdateReq();
        toGrandchild.setParentId(grandchild);
        GoviewException cycleError = catchThrowableOfType(
            () -> this.execute(TENANT_ID,
                () -> categoryService.update(root, toGrandchild, TENANT_ID, USER_ID)),
            GoviewException.class);
        assertThat(cycleError).isNotNull();
        assertThat(cycleError.getHttpStatus()).isEqualTo(409);

        List<GoviewCategoryNodeResp> tree = this.tree(TENANT_ID, "report");
        assertThat(tree.get(0).getChildren().get(0).getChildren()).hasSize(1);
    }

    @Test
    void shouldRejectDeletingCategoryWithChildrenOrObjects() {
        Long reportRoot = this.createCategory(TENANT_ID, "report", 0L, "销售分析");
        this.createCategory(TENANT_ID, "report", reportRoot, "华东");
        GoviewException childrenError = catchThrowableOfType(
            () -> this.execute(TENANT_ID,
                () -> categoryService.delete(reportRoot, TENANT_ID, USER_ID)),
            GoviewException.class);
        assertThat(childrenError).isNotNull();
        assertThat(childrenError.getHttpStatus()).isEqualTo(409);

        Long reportLeaf = this.createCategory(TENANT_ID, "report", 0L, "财务分析");
        this.createProject(TENANT_ID, reportLeaf);
        GoviewException projectError = catchThrowableOfType(
            () -> this.execute(TENANT_ID,
                () -> categoryService.delete(reportLeaf, TENANT_ID, USER_ID)),
            GoviewException.class);
        assertThat(projectError).isNotNull();
        assertThat(projectError.getHttpStatus()).isEqualTo(409);

        Long datasetLeaf = this.createCategory(TENANT_ID, "dataset", 0L, "数据集分类");
        this.insertDataset(TENANT_ID, datasetLeaf);
        GoviewException datasetError = catchThrowableOfType(
            () -> this.execute(TENANT_ID,
                () -> categoryService.delete(datasetLeaf, TENANT_ID, USER_ID)),
            GoviewException.class);
        assertThat(datasetError).isNotNull();
        assertThat(datasetError.getHttpStatus()).isEqualTo(409);
    }

    @Test
    void shouldFilterProjectsByCategoryAndDescendants() {
        Long root = this.createCategory(TENANT_ID, "report", 0L, "销售分析");
        Long child = this.createCategory(TENANT_ID, "report", root, "华东");
        Long grandchild = this.createCategory(TENANT_ID, "report", child, "上海");
        Long other = this.createCategory(TENANT_ID, "report", 0L, "财务分析");
        Long rootProject = this.createProject(TENANT_ID, root);
        Long childProject = this.createProject(TENANT_ID, child);
        Long grandchildProject = this.createProject(TENANT_ID, grandchild);
        Long otherProject = this.createProject(TENANT_ID, other);
        Long uncategorizedProject = this.createProject(TENANT_ID, null);

        Page<GoviewProjectItemResp> rootPage = this.execute(TENANT_ID,
            () -> projectService.page(1, 100, null, root,
                new GoviewPrincipal(USER_ID, TENANT_ID, GoviewScope.DESIGN, null)));
        assertThat(rootPage.getRecords()).allSatisfy(item -> assertThat(item.getCategoryId())
            .isIn(String.valueOf(root), String.valueOf(child), String.valueOf(grandchild)));

        List<Long> matched = this.projectIds(root, null);
        assertThat(matched).containsExactlyInAnyOrder(rootProject, childProject, grandchildProject);

        List<Long> uncategorized = this.projectIds(0L, null);
        assertThat(uncategorized).containsExactly(uncategorizedProject);

        assertThat(this.projectIds(other, null)).containsExactly(otherProject);
        assertThat(this.projectIds(null, null))
            .contains(rootProject, childProject, grandchildProject, otherProject,
                uncategorizedProject);
    }

    @Test
    void shouldClearProjectCategoryWithZero() {
        Long category = this.createCategory(TENANT_ID, "report", 0L, "待清空分类");
        Long project = this.createProject(TENANT_ID, category);
        GoviewProjectEditReq req = new GoviewProjectEditReq();
        req.setId(project);
        req.setCategoryId(0L);
        GoviewPrincipal principal = new GoviewPrincipal(USER_ID, TENANT_ID, GoviewScope.DESIGN,
            null);

        this.execute(TENANT_ID, () -> projectService.edit(req, principal));

        assertThat(this.projectIds(category, null)).doesNotContain(project);
        assertThat(this.projectIds(0L, null)).contains(project);
    }

    @Test
    void shouldFilterDatasetsByCategoryAndDescendants() {
        Long root = this.createCategory(TENANT_ID, "dataset", 0L, "数据集根");
        Long child = this.createCategory(TENANT_ID, "dataset", root, "子分类");
        Long grandchild = this.createCategory(TENANT_ID, "dataset", child, "孙分类");
        Long other = this.createCategory(TENANT_ID, "dataset", 0L, "其他分类");
        Long rootDataset = this.insertDataset(TENANT_ID, root);
        Long childDataset = this.insertDataset(TENANT_ID, child);
        Long grandchildDataset = this.insertDataset(TENANT_ID, grandchild);
        Long otherDataset = this.insertDataset(TENANT_ID, other);
        Long uncategorizedDataset = this.insertDataset(TENANT_ID, null);

        assertThat(this.datasetIds(root)).containsExactlyInAnyOrder(rootDataset, childDataset,
            grandchildDataset);
        assertThat(this.datasetIds(0L)).containsExactly(uncategorizedDataset);
        assertThat(this.datasetIds(other)).containsExactly(otherDataset);
    }

    @Test
    void shouldKeepCategoriesIsolatedByTenant() {
        Long ownCategory = this.createCategory(TENANT_ID, "report", 0L, "本租户分类");
        Long otherCategory = this.createCategory(OTHER_TENANT_ID, "report", 0L, "其他租户分类");

        assertThat(this.tree(TENANT_ID, "report")).extracting(GoviewCategoryNodeResp::getId)
            .contains(String.valueOf(ownCategory))
            .doesNotContain(String.valueOf(otherCategory));
        assertThat(this.tree(OTHER_TENANT_ID, "report"))
            .extracting(GoviewCategoryNodeResp::getId)
            .contains(String.valueOf(otherCategory))
            .doesNotContain(String.valueOf(ownCategory));

        GoviewException updateError = catchThrowableOfType(
            () -> this.execute(TENANT_ID,
                () -> categoryService.update(otherCategory, new GoviewCategoryUpdateReq(),
                    TENANT_ID, USER_ID)),
            GoviewException.class);
        assertThat(updateError).isNotNull();
        assertThat(updateError.getHttpStatus()).isEqualTo(404);

        GoviewException deleteError = catchThrowableOfType(
            () -> this.execute(TENANT_ID,
                () -> categoryService.delete(otherCategory, TENANT_ID, USER_ID)),
            GoviewException.class);
        assertThat(deleteError).isNotNull();
        assertThat(deleteError.getHttpStatus()).isEqualTo(404);
    }

    private Long createCategory(Long tenantId, String bizType, Long parentId, String name) {
        GoviewCategoryCreateReq req = new GoviewCategoryCreateReq();
        req.setBizType(bizType);
        req.setParentId(parentId);
        req.setName(name);
        Long id = this.execute(tenantId,
            () -> categoryService.create(req, tenantId, USER_ID));
        categoryIds.add(id);
        return id;
    }

    private Long createProject(Long tenantId, Long categoryId) {
        GoviewProjectCreateReq req = new GoviewProjectCreateReq();
        req.setProjectName("IT分类项目" + System.nanoTime());
        req.setCategoryId(categoryId);
        GoviewPrincipal principal = new GoviewPrincipal(USER_ID, tenantId, GoviewScope.DESIGN,
            null);
        String id = this.execute(tenantId, () -> projectService.create(req, principal));
        projectIds.add(Long.valueOf(id));
        return Long.valueOf(id);
    }

    private Long insertDataset(Long tenantId, Long categoryId) {
        long id = System.nanoTime();
        jdbcTemplate.update("""
            INSERT INTO goview_dataset
            (id, tenant_id, category_id, datasource_id, code, name, sql_text, max_rows,
             cache_seconds, status, create_user, create_time, deleted)
            VALUES (?, ?, ?, ?, ?, ?, ?, 10, 0, 1, ?, NOW(), 0)
            """, id, tenantId, categoryId, DATASOURCE_ID, "it_cat_" + id, "IT分类数据集", "SELECT 1",
            USER_ID);
        datasetIds.add(id);
        return id;
    }

    private List<GoviewCategoryNodeResp> tree(Long tenantId, String bizType) {
        return this.execute(tenantId, () -> categoryService.tree(bizType, tenantId));
    }

    private List<Long> projectIds(Long categoryId, String keywords) {
        GoviewPrincipal principal = new GoviewPrincipal(USER_ID, TENANT_ID, GoviewScope.DESIGN,
            null);
        Page<GoviewProjectItemResp> page = this.execute(TENANT_ID,
            () -> projectService.page(1, 100, keywords, categoryId, principal));
        return page.getRecords().stream().map(item -> Long.valueOf(item.getId())).toList();
    }

    private List<Long> datasetIds(Long categoryId) {
        GoviewDatasetQuery query = new GoviewDatasetQuery();
        query.setSize(100);
        query.setCategoryId(categoryId);
        Page<GoviewDatasetResp> page = this.execute(TENANT_ID,
            () -> datasetService.page(query, TENANT_ID));
        return page.getRecords().stream().map(GoviewDatasetResp::getId).toList();
    }

    private void execute(Long tenantId, Runnable runnable) {
        TenantUtils.execute(tenantId, runnable);
    }

    @SuppressWarnings("unchecked")
    private <T> T execute(Long tenantId, Supplier<T> supplier) {
        Object[] holder = new Object[1];
        TenantUtils.execute(tenantId, () -> holder[0] = supplier.get());
        return (T) holder[0];
    }
}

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

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;
import top.continew.admin.goview.auth.GoviewPrincipal;
import top.continew.admin.goview.auth.GoviewScope;
import top.continew.admin.goview.exception.GoviewException;
import top.continew.admin.goview.model.req.GoviewProjectCreateReq;
import top.continew.admin.goview.service.GoviewProjectService;
import top.continew.admin.it.BaseIntegrationTest;
import top.continew.starter.extension.tenant.util.TenantUtils;

import java.util.Map;
import java.util.function.Supplier;

/**
 * GoView 项目发布状态机集成测试（L2）
 *
 * <p>
 * 覆盖发布、取消发布与乐观锁对真实数据的影响：草稿快照、发布版本号、发布状态与版本冲突。
 * </p>
 *
 * @author wyf
 * @since 5.0.0
 */
@Testcontainers(disabledWithoutDocker = true)
class GoviewProjectPublishIntegrationTest extends BaseIntegrationTest {

    private static final Long DEFAULT_TENANT_ID = 0L;
    private static final Long USER_ID = 1L;
    private static final int STATE_PUBLISHED = 1;
    private static final int STATE_UNPUBLISHED = -1;

    @Autowired
    private GoviewProjectService goviewProjectService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private Long projectId;
    private GoviewPrincipal designPrincipal;
    private GoviewPrincipal viewPrincipal;

    @BeforeEach
    void createProject() {
        designPrincipal = new GoviewPrincipal(USER_ID, DEFAULT_TENANT_ID, GoviewScope.DESIGN, null);
        viewPrincipal = new GoviewPrincipal(USER_ID, DEFAULT_TENANT_ID, GoviewScope.VIEW, null);
        GoviewProjectCreateReq req = new GoviewProjectCreateReq();
        req.setProjectName("IT集成大屏" + System.nanoTime());
        projectId =
            this.execute(() -> Long.valueOf(goviewProjectService.create(req, designPrincipal)));
    }

    @AfterEach
    void removeProject() {
        if (projectId != null) {
            jdbcTemplate.update("DELETE FROM goview_project WHERE id = ?", projectId);
        }
    }

    /**
     * 发布应将草稿快照为已发布内容，发布版本号加一并置为已发布
     */
    @Test
    void publishShouldSnapshotDraft() {
        this.execute(
            () -> goviewProjectService.saveData(projectId, "{\"v\":1}", 0L, designPrincipal));

        this.execute(
            () -> goviewProjectService.publish(projectId, STATE_PUBLISHED, designPrincipal));

        Map<String, Object> row = this.selectProject();
        assertThat(this.intOf(row.get("state"))).as("发布后状态应为 1").isEqualTo(STATE_PUBLISHED);
        assertThat(row.get("published_content")).as("已发布内容应等于发布时的草稿")
            .isEqualTo("{\"v\":1}");
        assertThat(this.intOf(row.get("published_version"))).as("首次发布版本号应为 1").isEqualTo(1);
        assertThat(this.intOf(row.get("version"))).as("发布不改动草稿乐观锁版本").isEqualTo(1);
    }

    /**
     * 取消发布只变更状态，已发布快照与发布版本号保持不变
     */
    @Test
    void unpublishShouldKeepSnapshot() {
        this.execute(
            () -> goviewProjectService.saveData(projectId, "{\"v\":1}", 0L, designPrincipal));
        this.execute(
            () -> goviewProjectService.publish(projectId, STATE_PUBLISHED, designPrincipal));

        this.execute(
            () -> goviewProjectService.publish(projectId, STATE_UNPUBLISHED, designPrincipal));

        Map<String, Object> row = this.selectProject();
        assertThat(this.intOf(row.get("state"))).as("取消发布后状态应为 -1").isEqualTo(STATE_UNPUBLISHED);
        assertThat(row.get("published_content")).as("取消发布不应清空快照")
            .isEqualTo("{\"v\":1}");
        assertThat(this.intOf(row.get("published_version"))).as("取消发布不应改动发布版本号").isEqualTo(1);
    }

    /**
     * 再次发布应更新快照并递增发布版本号，查看范围始终读到最近一次发布的快照
     */
    @Test
    void republishShouldRefreshSnapshotAndBumpVersion() {
        this.execute(
            () -> goviewProjectService.saveData(projectId, "{\"v\":1}", 0L, designPrincipal));
        this.execute(
            () -> goviewProjectService.publish(projectId, STATE_PUBLISHED, designPrincipal));
        this.execute(
            () -> goviewProjectService.saveData(projectId, "{\"v\":2}", 1L, designPrincipal));

        assertThat(this.execute(() -> goviewProjectService.getData(projectId, viewPrincipal)
            .getContent())).as("草稿修改未发布时查看范围应读到旧快照").isEqualTo("{\"v\":1}");

        this.execute(
            () -> goviewProjectService.publish(projectId, STATE_PUBLISHED, designPrincipal));

        assertThat(this.execute(() -> goviewProjectService.getData(projectId, viewPrincipal)
            .getContent())).as("再次发布后查看范围应读到新快照").isEqualTo("{\"v\":2}");
        assertThat(this.intOf(this.selectProject().get("published_version"))).as("再次发布版本号应为 2")
            .isEqualTo(2);
    }

    /**
     * 基于过期版本的保存应被乐观锁拒绝，草稿内容保持不变
     */
    @Test
    void staleSaveShouldBeRejected() {
        this.execute(
            () -> goviewProjectService.saveData(projectId, "{\"v\":1}", 0L, designPrincipal));

        GoviewException e = catchThrowableOfType(
            () -> this.execute(() -> goviewProjectService.saveData(projectId, "{\"stale}", 0L,
                designPrincipal)),
            GoviewException.class);

        assertThat(e).as("过期版本保存应抛出冲突").isNotNull();
        assertThat(e.getHttpStatus()).isEqualTo(409);
        assertThat(this.selectProject().get("draft_content")).as("冲突保存不应覆盖草稿")
            .isEqualTo("{\"v\":1}");
    }

    private void execute(Runnable runnable) {
        TenantUtils.execute(DEFAULT_TENANT_ID, runnable);
    }

    @SuppressWarnings("unchecked")
    private <T> T execute(Supplier<T> supplier) {
        Object[] holder = new Object[1];
        TenantUtils.execute(DEFAULT_TENANT_ID, () -> holder[0] = supplier.get());
        return (T) holder[0];
    }

    private int intOf(Object value) {
        return ((Number) value).intValue();
    }

    private Map<String, Object> selectProject() {
        return jdbcTemplate.queryForMap("SELECT state, draft_content, published_content, "
            + "published_version, version FROM goview_project WHERE id = ?", projectId);
    }
}

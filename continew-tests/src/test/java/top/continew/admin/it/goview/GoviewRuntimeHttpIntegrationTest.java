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

import cn.dev33.satoken.context.mock.SaTokenContextMockUtil;
import cn.dev33.satoken.stp.StpUtil;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import top.continew.admin.common.enums.DisEnableStatusEnum;
import top.continew.admin.goview.auth.GoviewPrincipal;
import top.continew.admin.goview.auth.GoviewScope;
import top.continew.admin.goview.auth.GoviewTokenService;
import top.continew.admin.it.BaseIntegrationTest;
import top.continew.admin.system.model.entity.StorageDO;
import top.continew.admin.system.service.StorageService;

import jakarta.servlet.Filter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * GoView 运行时 HTTP 层集成测试
 *
 * <p>
 * 在集成测试共享的 Spring 上下文上搭建 MockMvc，挂载全部 Servlet 过滤器与 MVC 拦截器，经 HTTP 语义验证运行时接口的
 * 鉴权边界、GoView 信封形状与项目读写链路。Goview 令牌由 {@link GoviewTokenService} 签发，不绕开拦截器。
 * </p>
 *
 * @author wyf
 * @since 5.0.0
 */
class GoviewRuntimeHttpIntegrationTest extends BaseIntegrationTest {

    private static final String RUNTIME = "/goview/runtime";
    private static final String AUTHORIZATION = "Authorization";
    private static final String TENANT_HEADER = "X-Tenant-Id";
    private static final Long DEFAULT_TENANT_ID = 0L;
    private static final Long OTHER_TENANT_ID = 88888888L;
    private static final Long ADMIN_USER_ID = 1L;
    private static final Long TOKEN_USER_ID = 2L;
    private static final Long DEFAULT_STORAGE_ID = 1L;
    private static final int MB = 1024 * 1024;
    private static final int CONTENT_MAX_BYTES = 5 * MB;

    @Autowired
    private GoviewTokenService goviewTokenService;

    @Autowired
    private StorageService storageService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private ObjectMapper objectMapper;

    private MockMvc mockMvc;
    private final List<Long> createdProjectIds = new ArrayList<>();
    private final List<Long> createdDatasetIds = new ArrayList<>();
    private boolean adminLoggedIn;

    @BeforeEach
    void setUpMockMvc() {
        List<Filter> filters = new ArrayList<>();
        webApplicationContext.getBeansOfType(FilterRegistrationBean.class).values()
            .forEach(registration -> filters.add(registration.getFilter()));
        webApplicationContext.getBeansOfType(Filter.class).values().forEach(filter -> {
            if (!filters.contains(filter)) {
                filters.add(filter);
            }
        });
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
            .addFilters(filters.toArray(new Filter[0]))
            .build();
    }

    @AfterEach
    void cleanUp() {
        if (adminLoggedIn) {
            StpUtil.logout(ADMIN_USER_ID);
            SaTokenContextMockUtil.clearContext();
        }
        for (Long id : createdProjectIds) {
            jdbcTemplate.update("DELETE FROM goview_project WHERE id = ?", id);
        }
        for (Long id : createdDatasetIds) {
            jdbcTemplate.update("DELETE FROM goview_dataset WHERE id = ?", id);
        }
    }

    /**
     * 无令牌访问运行时接口回 HTTP 401，且响应体为 GoView 信封
     */
    @Test
    void listWithoutTokenShouldReturn401() throws Exception {
        HttpResult result = this.perform(MockMvcRequestBuilders.get(RUNTIME + "/project/list"));

        this.assertEnvelopeError(result, 401);
    }

    /**
     * Admin 登录态令牌对运行时接口无效，回 HTTP 401
     *
     * <p>
     * 登录态由 {@code StpUtil.login} 建立，并经 {@code StpUtil.getLoginIdByToken} 确认可被 Sa-Token 识别。
     * </p>
     */
    @Test
    void adminTokenShouldNotAccessRuntime() throws Exception {
        String adminToken = this.loginAdmin();

        // 响应由 Admin 侧的登录态校验先行给出，不是 GoView 信封，此处只约束 HTTP 状态码
        HttpResult result = this.perform(MockMvcRequestBuilders.get(RUNTIME + "/project/list")
            .header(AUTHORIZATION, "Bearer " + adminToken)
            .header(TENANT_HEADER, String.valueOf(DEFAULT_TENANT_ID)));
        assertThat(result.status()).as("Admin 令牌调运行时接口应回 401，响应：%s", result.body())
            .isEqualTo(401);
        assertThat(result.read("code")).asString().isEqualTo("401");
    }

    /**
     * Goview 令牌不能用于 Admin 接口，回 HTTP 401
     */
    @Test
    void goviewTokenShouldNotAccessAdminApi() throws Exception {
        String token = this.designToken(DEFAULT_TENANT_ID);

        HttpResult user = this.perform(this.get(token, "/system/user"));
        assertThat(user.status()).as("Goview 令牌调 /system/user 应回 401").isEqualTo(401);
        assertThat(user.read("code")).asString().isEqualTo("401");

        HttpResult userInfo = this.perform(this.get(token, "/auth/user/info"));
        assertThat(userInfo.status()).as("Goview 令牌调 /auth/user/info 应回 401").isEqualTo(401);
    }

    /**
     * 列表接口 {@code code} 为整数 200，{@code count} 与 {@code data} 平级
     */
    @Test
    void listShouldReturnGoViewEnvelopeWithSiblingCount() throws Exception {
        String projectName = "HTTP列表大屏" + System.nanoTime();
        Long projectId = this.createProject(projectName);

        HttpResult result = this.perform(this
            .get(this.designToken(DEFAULT_TENANT_ID), RUNTIME + "/project/list")
            .queryParam("page", "1")
            .queryParam("limit", "12"));

        assertThat(result.status()).isEqualTo(200);
        Map<String, Object> body = result.readMap("$");
        assertThat(body.keySet()).as("顶层键应含 count")
            .contains("code", "message", "count", "data");
        assertThat(body.get("code")).as("code 应为整数").isInstanceOf(Integer.class);
        assertThat(((Integer) body.get("code")).intValue()).isEqualTo(200);
        assertThat(body.get("count")).as("count 应为数值").isInstanceOf(Number.class);
        assertThat(((Number) body.get("count")).longValue()).isGreaterThanOrEqualTo(1);
        List<?> data = (List<?>) body.get("data");
        assertThat(data.size()).isLessThanOrEqualTo(12);
        assertThat(data).allSatisfy(item -> assertThat(((Map<?, ?>) item).containsKey("count"))
            .as("列表项不应嵌套 count").isFalse());
        assertThat(data).anySatisfy(item -> {
            Map<?, ?> project = (Map<?, ?>) item;
            assertThat(project.get("id")).isEqualTo(String.valueOf(projectId));
            assertThat(project.get("projectName")).isEqualTo(projectName);
            assertThat(project.get("state")).isEqualTo(-1);
        });
    }

    /**
     * 创建 → 读取 → 保存（multipart）→ 发布全链路成功
     */
    @Test
    void createSavePublishChainShouldSucceed() throws Exception {
        Long projectId = this.createProject("HTTP全链路大屏" + System.nanoTime());
        String designToken = this.designToken(DEFAULT_TENANT_ID);

        HttpResult before = this.perform(this
            .get(designToken, RUNTIME + "/project/getData")
            .queryParam("projectId", String.valueOf(projectId)));
        assertThat(before.status()).isEqualTo(200);
        assertThat(before.readMap("data")).containsEntry("id", String.valueOf(projectId));
        assertThat(((Number) before.read("data.version")).longValue()).isEqualTo(0L);

        String content = "x".repeat(MB) + "#tail";
        HttpResult save = this.perform(this.saveRequest(designToken, projectId, content, 0L));
        assertThat(save.status()).isEqualTo(200);
        assertThat(((Number) save.read("code")).intValue()).as("保存响应：%s", save.body())
            .isEqualTo(200);

        this.publish(designToken, projectId, 1);

        HttpResult after = this.perform(this
            .get(designToken, RUNTIME + "/project/getData")
            .queryParam("projectId", String.valueOf(projectId)));
        assertThat(((Number) after.read("data.version")).longValue())
            .as("发布不改动草稿乐观锁版本").isEqualTo(1L);
        assertThat(((Number) after.read("data.state")).intValue()).isEqualTo(1);
        assertThat(((Number) after.read("data.publishedVersion")).intValue()).isEqualTo(1);
        assertThat((String) after.read("data.content")).isEqualTo(content);
    }

    /**
     * 查看范围只读到已发布快照，草稿修改未发布时预览内容不变
     */
    @Test
    void viewScopeShouldReturnPublishedSnapshot() throws Exception {
        Long projectId = this.createProject("HTTP快照大屏" + System.nanoTime());
        String designToken = this.designToken(DEFAULT_TENANT_ID);
        String viewToken = this.viewToken(DEFAULT_TENANT_ID);

        this.assertOk(this.perform(this.saveRequest(designToken, projectId, "{\"v\":1}", 0L)));
        this.publish(designToken, projectId, 1);
        this.assertOk(this.perform(
            this.saveRequest(designToken, projectId, "{\"v\":2 draft}", 1L)));

        HttpResult design = this.perform(this
            .get(designToken, RUNTIME + "/project/getData")
            .queryParam("projectId", String.valueOf(projectId)));
        assertThat((String) design.read("data.content")).isEqualTo("{\"v\":2 draft}");

        HttpResult view = this.perform(this
            .get(viewToken, RUNTIME + "/project/getData")
            .queryParam("projectId", String.valueOf(projectId)));
        assertThat(view.status()).isEqualTo(200);
        assertThat(((Number) view.read("code")).intValue()).isEqualTo(200);
        assertThat((String) view.read("data.content")).as("查看范围应读到已发布快照")
            .isEqualTo("{\"v\":1}");
    }

    /**
     * 查看范围为只读，写操作回 HTTP 403
     */
    @Test
    void viewScopeShouldBeReadOnly() throws Exception {
        String viewToken = this.viewToken(DEFAULT_TENANT_ID);

        this.assertEnvelopeError(this.perform(this.postJson(viewToken, RUNTIME + "/project/create",
            Map.of("projectName", "readonly"))), 403);
    }

    /**
     * 他租户令牌访问本项目回 404，请求头中的租户 ID 不能换取访问权
     */
    @Test
    void otherTenantShouldNotAccessProject() throws Exception {
        String projectName = "HTTP跨租户大屏" + System.nanoTime();
        Long projectId = this.createProject(projectName);
        String otherToken = this.designToken(OTHER_TENANT_ID);

        this.assertEnvelopeError(this.perform(this
            .get(otherToken, RUNTIME + "/project/getData")
            .queryParam("projectId", String.valueOf(projectId))), 404);
        this.assertEnvelopeError(this.perform(this
            .get(otherToken, RUNTIME + "/project/getData")
            .header(TENANT_HEADER, String.valueOf(DEFAULT_TENANT_ID))
            .queryParam("projectId", String.valueOf(projectId))), 404);
        this.assertEnvelopeError(this
            .perform(this.saveRequest(otherToken, projectId, "{\"hijack}", null)), 404);

        // 库中不存在其他租户，租户拦截器对不存在的租户头直接拒绝；此处只断言拒绝时不泄露项目数据
        HttpResult rejected = this.perform(this
            .get(this.designToken(DEFAULT_TENANT_ID), RUNTIME + "/project/getData")
            .header(TENANT_HEADER, String.valueOf(OTHER_TENANT_ID))
            .queryParam("projectId", String.valueOf(projectId)));
        assertThat(rejected.body()).doesNotContain(projectName);
    }

    /**
     * 恰为 5 MB 的内容保存成功，再多 1 字节回 HTTP 413
     */
    @Test
    void oversizedContentShouldReturn413() throws Exception {
        Long projectId = this.createProject("HTTP超限大屏" + System.nanoTime());
        String token = this.designToken(DEFAULT_TENANT_ID);

        this.assertOk(
            this.perform(this.saveRequest(token, projectId, "y".repeat(CONTENT_MAX_BYTES), 0L)));
        this.assertEnvelopeError(this
            .perform(this.saveRequest(token, projectId, "x".repeat(CONTENT_MAX_BYTES + 1), null)),
            413);
    }

    /**
     * 过期版本号保存回 HTTP 409，草稿不被覆盖
     */
    @Test
    void staleVersionSaveShouldReturn409() throws Exception {
        Long projectId = this.createProject("HTTP冲突大屏" + System.nanoTime());
        String designToken = this.designToken(DEFAULT_TENANT_ID);
        this.assertOk(this.perform(this.saveRequest(designToken, projectId, "{\"v\":1}", 0L)));

        this.assertEnvelopeError(this
            .perform(this.saveRequest(designToken, projectId, "{\"stale}", 0L)), 409);
        assertThat(jdbcTemplate.queryForObject(
            "SELECT draft_content FROM goview_project WHERE id = ?", String.class, projectId))
            .isEqualTo("{\"v\":1}");
    }

    /**
     * 运行时令牌上传成功，sys_file.create_user 取令牌中的 userId
     */
    @Test
    void uploadWithRuntimeTokenShouldPersistTokenUser(@TempDir Path uploadDir) throws Exception {
        String originalName = "goview-upload-" + System.nanoTime() + ".txt";
        StorageDO storage = storageService.getById(DEFAULT_STORAGE_ID);
        String originalBucketName = storage.getBucketName();
        boolean goviewDirExists = jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM sys_file WHERE path = '/goview' AND type = 0", Integer.class) > 0;
        storage.setBucketName(uploadDir.toAbsolutePath() + "/");
        storageService.load(storage);
        try {
            String token = goviewTokenService.issue(new GoviewPrincipal(TOKEN_USER_ID,
                DEFAULT_TENANT_ID, GoviewScope.DESIGN, null));
            MockMultipartFile file = new MockMultipartFile("object", originalName,
                MediaType.TEXT_PLAIN_VALUE, "thumbnail".getBytes(StandardCharsets.UTF_8));
            HttpResult result = this.perform(MockMvcRequestBuilders
                .multipart(RUNTIME + "/project/upload")
                .file(file)
                .header(AUTHORIZATION, "Bearer " + token));

            assertThat(result.status()).as("响应：%s", result.body()).isEqualTo(200);
            assertThat(((Number) result.read("code")).intValue()).as("响应：%s", result.body())
                .isEqualTo(200);
            assertThat((String) result.read("data.fileName")).isEqualTo(originalName);
            Long createUser = jdbcTemplate.queryForObject(
                "SELECT create_user FROM sys_file WHERE original_name = ? AND deleted = 0",
                Long.class, originalName);
            assertThat(createUser).as("sys_file.create_user 应取运行时令牌中的 userId")
                .isEqualTo(TOKEN_USER_ID);
        } finally {
            jdbcTemplate.update("DELETE FROM sys_file WHERE original_name = ?", originalName);
            if (!goviewDirExists) {
                jdbcTemplate.update("DELETE FROM sys_file WHERE path = '/goview' AND type = 0");
            }
            storage.setBucketName(originalBucketName);
            storageService.load(storage);
        }
    }

    /**
     * design 令牌可读到本租户启用数据集的选项，且响应不含 SQL 与数据源实现细节
     */
    @Test
    void datasetOptionsShouldReturnEnabledDatasetsWithoutImplementationDetails() throws Exception {
        String suffix = String.valueOf(System.nanoTime());
        String code = "opt_code_" + suffix;
        String name = "选项数据集" + suffix;
        this.createDataset(DEFAULT_TENANT_ID, code, name, DisEnableStatusEnum.ENABLE.getValue(),
            "[{\"name\":\"startTime\",\"type\":\"date\",\"required\":true,\"defaultValue\":\"2026-01-01\"}]",
            2000);
        this.createDataset(DEFAULT_TENANT_ID, "disabled_" + suffix, "停用数据集" + suffix,
            DisEnableStatusEnum.DISABLE.getValue(), null, 10);

        HttpResult result = this.perform(this
            .get(this.designToken(DEFAULT_TENANT_ID), RUNTIME + "/dataset/options")
            .queryParam("keyword", suffix));

        assertThat(result.status()).as("响应：%s", result.body()).isEqualTo(200);
        assertThat(((Number) result.read("code")).intValue()).isEqualTo(200);
        assertThat((String) result.read("message")).isEmpty();
        List<?> data = (List<?>) result.read("data");
        assertThat(data).hasSize(1);
        Map<?, ?> option = (Map<?, ?>) data.get(0);
        assertThat(option.keySet().stream().map(Object::toString).toList())
            .containsExactlyInAnyOrder("code", "name", "maxRows", "params");
        assertThat(option.get("code")).isEqualTo(code);
        assertThat(option.get("name")).isEqualTo(name);
        assertThat(((Number) option.get("maxRows")).intValue()).isEqualTo(2000);
        List<?> params = (List<?>) option.get("params");
        assertThat(params).hasSize(1);
        Map<?, ?> param = (Map<?, ?>) params.get(0);
        assertThat(param.keySet().stream().map(Object::toString).toList())
            .containsExactlyInAnyOrder("name", "type", "required", "defaultValue");
        assertThat(param.get("name")).isEqualTo("startTime");
        assertThat(param.get("type")).isEqualTo("date");
        assertThat(param.get("required")).isEqualTo(true);
        assertThat(param.get("defaultValue")).isEqualTo("2026-01-01");
        assertThat(result.body()).doesNotContain("sqlText", "datasourceId", "jdbcUrl", "SELECT 1",
            "password");
    }

    /**
     * view 令牌查询数据集选项回 HTTP 403
     */
    @Test
    void datasetOptionsShouldRejectViewScope() throws Exception {
        this.assertEnvelopeError(this.perform(this
            .get(this.viewToken(DEFAULT_TENANT_ID), RUNTIME + "/dataset/options")), 403);
    }

    /**
     * keyword 匹配编码或名称，trim 后为空则不过滤
     */
    @Test
    void datasetOptionsShouldFilterByKeyword() throws Exception {
        String suffix = String.valueOf(System.nanoTime());
        String code = "filter_code_" + suffix;
        String name = "过滤名称" + suffix;
        this.createDataset(DEFAULT_TENANT_ID, code, name, DisEnableStatusEnum.ENABLE.getValue(),
            null, 10);
        this.createDataset(DEFAULT_TENANT_ID, "other_" + suffix, "无关名称" + suffix,
            DisEnableStatusEnum.ENABLE.getValue(), null, 20);

        HttpResult byCode = this.perform(this
            .get(this.designToken(DEFAULT_TENANT_ID), RUNTIME + "/dataset/options")
            .queryParam("keyword", code));
        assertThat(byCode.status()).isEqualTo(200);
        assertThat((List<?>) byCode.read("data")).hasSize(1);
        assertThat(((Map<?, ?>) ((List<?>) byCode.read("data")).get(0)).get("code"))
            .isEqualTo(code);

        HttpResult byName = this.perform(this
            .get(this.designToken(DEFAULT_TENANT_ID), RUNTIME + "/dataset/options")
            .queryParam("keyword", "过滤名称"));
        assertThat(byName.status()).isEqualTo(200);
        assertThat((List<?>) byName.read("data")).hasSize(1);
        assertThat(((Map<?, ?>) ((List<?>) byName.read("data")).get(0)).get("name"))
            .isEqualTo(name);

        HttpResult blank = this.perform(this
            .get(this.designToken(DEFAULT_TENANT_ID), RUNTIME + "/dataset/options")
            .queryParam("keyword", "   "));
        assertThat(blank.status()).isEqualTo(200);
        assertThat((List<?>) blank.read("data")).hasSizeGreaterThanOrEqualTo(2);
    }

    /**
     * limit 默认 50、上限 100，超出上限按 100 处理
     */
    @Test
    void datasetOptionsShouldApplyLimit() throws Exception {
        String suffix = String.valueOf(System.nanoTime());
        for (int i = 0; i < 3; i++) {
            this.createDataset(DEFAULT_TENANT_ID, "limit_" + i + "_" + suffix,
                "限额数据集" + i + suffix, DisEnableStatusEnum.ENABLE.getValue(), null, 10);
        }

        HttpResult limited = this.perform(this
            .get(this.designToken(DEFAULT_TENANT_ID), RUNTIME + "/dataset/options")
            .queryParam("keyword", suffix).queryParam("limit", 2));
        assertThat(limited.status()).isEqualTo(200);
        assertThat((List<?>) limited.read("data")).hasSize(2);

        HttpResult defaultLimit = this.perform(this
            .get(this.designToken(DEFAULT_TENANT_ID), RUNTIME + "/dataset/options")
            .queryParam("keyword", suffix));
        assertThat(defaultLimit.status()).isEqualTo(200);
        assertThat((List<?>) defaultLimit.read("data")).hasSize(3);

        HttpResult capped = this.perform(this
            .get(this.designToken(DEFAULT_TENANT_ID), RUNTIME + "/dataset/options")
            .queryParam("keyword", suffix).queryParam("limit", 1000));
        assertThat(capped.status()).isEqualTo(200);
        assertThat((List<?>) capped.read("data")).hasSize(3);
    }

    /**
     * 跨租户数据集不可见，请求头中的租户 ID 不能改变令牌租户
     */
    @Test
    void datasetOptionsShouldNotSeeOtherTenant() throws Exception {
        String suffix = String.valueOf(System.nanoTime());
        String otherCode = "other_tenant_" + suffix;
        this.createDataset(OTHER_TENANT_ID, otherCode, "他租户数据集" + suffix,
            DisEnableStatusEnum.ENABLE.getValue(), null, 10);
        String ownCode = "own_tenant_" + suffix;
        this.createDataset(DEFAULT_TENANT_ID, ownCode, "本租户数据集" + suffix,
            DisEnableStatusEnum.ENABLE.getValue(), null, 10);

        HttpResult result = this.perform(this
            .get(this.designToken(DEFAULT_TENANT_ID), RUNTIME + "/dataset/options")
            .queryParam("keyword", suffix));
        assertThat(result.status()).as("响应：%s", result.body()).isEqualTo(200);
        assertThat(result.body()).doesNotContain(otherCode).doesNotContain("他租户数据集");
        assertThat(result.body()).contains(ownCode);

        // 请求头中的租户 ID 不可信，伪造的租户头不能换取他租户数据
        HttpResult spoofed = this.perform(this
            .get(this.designToken(DEFAULT_TENANT_ID), RUNTIME + "/dataset/options")
            .queryParam("keyword", suffix)
            .header(TENANT_HEADER, String.valueOf(OTHER_TENANT_ID)));
        assertThat(spoofed.body()).doesNotContain(otherCode).doesNotContain("他租户数据集");
    }

    private void createDataset(long tenantId, String code, String name, int status,
        String paramsJson, int maxRows) {
        long id = Math.abs(System.nanoTime());
        jdbcTemplate.update("INSERT INTO goview_dataset (id, tenant_id, datasource_id, code, name, "
            + "sql_text, params_json, max_rows, cache_seconds, status, create_user, create_time, deleted) "
            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, NOW(), 0)", id, tenantId, 1L, code,
            name, "SELECT 1", paramsJson, maxRows, 0, status, ADMIN_USER_ID);
        createdDatasetIds.add(id);
    }

    private void assertEnvelopeError(HttpResult result, int expectedStatus) {
        assertThat(result.status()).as("响应：%s", result.body()).isEqualTo(expectedStatus);
        assertThat(((Number) result.read("code")).intValue()).isEqualTo(expectedStatus);
        assertThat(result.read("message")).isNotNull();
    }

    private void assertOk(HttpResult result) {
        assertThat(result.status()).as("响应：%s", result.body()).isEqualTo(200);
        assertThat(((Number) result.read("code")).intValue()).as("响应：%s", result.body())
            .isEqualTo(200);
    }

    private HttpResult perform(Req request) throws Exception {
        return this.perform(request.builder());
    }

    private HttpResult perform(AbstractMockHttpServletRequestBuilder<?> request) throws Exception {
        MvcResult mvcResult = mockMvc.perform(request).andReturn();
        return new HttpResult(mvcResult.getResponse().getStatus(), mvcResult.getResponse()
            .getContentAsString(StandardCharsets.UTF_8));
    }

    private Req get(String token, String path) {
        return new Req(MockMvcRequestBuilders.get(path).header(AUTHORIZATION, "Bearer " + token));
    }

    private AbstractMockHttpServletRequestBuilder<?> postJson(String token, String path,
        Object body) {
        try {
            return MockMvcRequestBuilders.post(path)
                .header(AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body));
        } catch (JacksonException e) {
            throw new IllegalStateException("测试请求体序列化失败", e);
        }
    }

    // MockMvc 不解析 multipart 请求体：表单字段经 param 提供，与容器解析后的请求参数等价
    private AbstractMockHttpServletRequestBuilder<?> saveRequest(String token, Long projectId,
        String content, Long version) {
        MockMultipartHttpServletRequestBuilder request = MockMvcRequestBuilders
            .multipart(RUNTIME + "/project/save/data")
            .param("projectId", String.valueOf(projectId))
            .param("content", content);
        if (version != null) {
            request.param("version", String.valueOf(version));
        }
        return request.header(AUTHORIZATION, "Bearer " + token);
    }

    private void publish(String token, Long projectId, int state) throws Exception {
        this.assertOk(this.perform(MockMvcRequestBuilders.put(RUNTIME + "/project/publish")
            .header(AUTHORIZATION, "Bearer " + token)
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(Map.of("id", projectId, "state", state)))));
    }

    private String designToken(Long tenantId) {
        return goviewTokenService.issue(
            new GoviewPrincipal(ADMIN_USER_ID, tenantId, GoviewScope.DESIGN, null));
    }

    private String viewToken(Long tenantId) {
        return goviewTokenService
            .issue(new GoviewPrincipal(ADMIN_USER_ID, tenantId, GoviewScope.VIEW, null));
    }

    private String loginAdmin() {
        SaTokenContextMockUtil.setMockContext();
        StpUtil.login(ADMIN_USER_ID);
        adminLoggedIn = true;
        String token = StpUtil.getTokenValue();
        // 裸登录态不含客户端与会话附加信息，Admin 接口在 HTTP 层不认它；其有效性只能在进程内确认
        assertThat(String.valueOf(StpUtil.getLoginIdByToken(token)))
            .isEqualTo(String.valueOf(ADMIN_USER_ID));
        return token;
    }

    private Long createProject(String projectName) throws Exception {
        HttpResult response = this.perform(this
            .postJson(this.designToken(DEFAULT_TENANT_ID), RUNTIME + "/project/create",
                Map.of("projectName", projectName, "remarks", "HTTP 集成测试")));
        this.assertOk(response);
        Long projectId = Long.valueOf((String) response.read("data.id"));
        createdProjectIds.add(projectId);
        return projectId;
    }

    /**
     * 请求构造器包装：统一普通请求与 multipart 请求的链式调用
     *
     * @param builder 底层请求构造器
     */
    private record Req(AbstractMockHttpServletRequestBuilder<?> builder) {

        Req queryParam(String name, Object value) {
            builder.queryParam(name, String.valueOf(value));
            return this;
        }

        Req header(String name, Object value) {
            builder.header(name, value);
            return this;
        }
    }

    /**
     * 响应快照
     *
     * @param status HTTP 状态码
     * @param body   响应体
     */
    private record HttpResult(int status, String body) {

        Object read(String path) {
            return JsonPath.parse(body).read(path);
        }

        @SuppressWarnings("unchecked")
        Map<String, Object> readMap(String path) {
            return JsonPath.parse(body).read(path);
        }
    }
}

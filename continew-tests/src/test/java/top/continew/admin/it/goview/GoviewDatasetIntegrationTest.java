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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertThrows;

import cn.dev33.satoken.context.mock.SaTokenContextMockUtil;
import cn.dev33.satoken.stp.StpUtil;
import cn.dev33.satoken.stp.parameter.SaLoginParameter;
import cn.hutool.crypto.SecureUtil;
import cn.hutool.crypto.asymmetric.KeyType;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.core.env.Environment;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.ObjectMapper;
import top.continew.admin.common.context.UserContext;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.admin.common.enums.DisEnableStatusEnum;
import top.continew.admin.goview.auth.GoviewPrincipal;
import top.continew.admin.goview.auth.GoviewScope;
import top.continew.admin.goview.auth.GoviewTokenService;
import top.continew.admin.goview.enums.GoviewDataSourceTypeEnum;
import top.continew.admin.goview.exception.GoviewException;
import top.continew.admin.goview.model.query.GoviewDataSourceQuery;
import top.continew.admin.goview.model.req.GoviewDataSourceReq;
import top.continew.admin.goview.model.req.GoviewDataSourceTestReq;
import top.continew.admin.goview.model.req.GoviewDataSourceUpdateReq;
import top.continew.admin.goview.model.req.GoviewDatasetParamReq;
import top.continew.admin.goview.model.req.GoviewDatasetReq;
import top.continew.admin.goview.model.resp.GoviewDatasetPreviewResp;
import top.continew.admin.goview.service.GoviewDataSourceService;
import top.continew.admin.goview.service.GoviewDatasetService;
import top.continew.admin.it.BaseIntegrationTest;
import top.continew.starter.auth.refresh.token.api.AuthSessionConstants;
import top.continew.starter.auth.refresh.token.support.AccessSessionCache;
import top.continew.starter.extension.tenant.util.TenantUtils;

import jakarta.servlet.Filter;
import java.lang.reflect.Constructor;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * GoView 数据源与数据集集成测试
 *
 * <p>
 * 在主 MySQL 容器内创建独立表作为外部数据源，覆盖密码密文落库、测试连接、预览、行数截断、
 * 查询超时、运行时取数、停用、跨租户 404 与引用删除保护；运行时接口经 HTTP 语义验证 GoView 信封。
 * </p>
 *
 * @author wyf
 * @since 5.0.0
 */
class GoviewDatasetIntegrationTest extends BaseIntegrationTest {

    private static final long TENANT_ID = 0L;
    private static final long USER_ID = 1L;
    private static final String TENANT_HEADER = "X-Tenant-Id";
    private static final String EXTERNAL_TABLE = "goview_it_sales";
    private static final String AUTHORIZATION = "Authorization";
    private static final Pattern MYSQL_URL_PATTERN =
        Pattern.compile("jdbc:(?:p6spy:)?mysql://([^/:]+):(\\d+)/([^?;]+)");

    @Autowired
    private GoviewDataSourceService dataSourceService;

    @Autowired
    private GoviewDatasetService datasetService;

    @Autowired
    private GoviewTokenService tokenService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private Environment environment;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private AccessSessionCache accessSessionCache;

    private MockMvc mockMvc;
    private Long dataSourceId;
    private Long datasetId;
    private Long limitedDatasetId;
    private String datasetCode;
    private String limitedDatasetCode;
    private String externalUrl;
    private String externalUser;
    private String externalPassword;
    private String adminToken;
    private String adminSessionId;

    @BeforeEach
    void setUp() throws Exception {
        this.prepareExternalDatabase();
        this.createDataSourceAndDatasets();
        this.prepareMockMvc();
        this.loginAdmin();
    }

    @AfterEach
    void cleanUp() {
        if (adminSessionId != null) {
            accessSessionCache.invalidate(adminSessionId);
        }
        if (limitedDatasetId != null) {
            jdbcTemplate.update("DELETE FROM goview_dataset WHERE id = ?", limitedDatasetId);
        }
        if (datasetId != null) {
            jdbcTemplate.update("DELETE FROM goview_dataset WHERE id = ?", datasetId);
        }
        if (dataSourceId != null) {
            jdbcTemplate.update("DELETE FROM goview_datasource WHERE id = ?", dataSourceId);
        }
        jdbcTemplate.execute("DROP TABLE IF EXISTS " + EXTERNAL_TABLE);
    }

    @Test
    void shouldStoreEncryptedPasswordAndHideIt() {
        String storedPassword = jdbcTemplate.queryForObject(
            "SELECT password FROM goview_datasource WHERE id = ?", String.class, dataSourceId);

        assertThat(storedPassword).isNotBlank().isNotEqualTo(externalPassword);

        GoviewDataSourceQuery query = new GoviewDataSourceQuery();
        var page = this.execute(TENANT_ID, () -> dataSourceService.page(query, TENANT_ID));
        assertThat(page.getRecords()).anySatisfy(item -> {
            assertThat(item.getId()).isEqualTo(dataSourceId);
            assertThat(item.getHasPassword()).isTrue();
        });
    }

    @Test
    void shouldTestConnectionWithCorrectAndWrongPassword() {
        var success = this
            .execute(TENANT_ID, () -> dataSourceService.testConnection(dataSourceId, TENANT_ID));
        assertThat(success.success()).isTrue();
        assertThat(success.message()).isEqualTo("连接成功");

        GoviewDataSourceTestReq wrong = new GoviewDataSourceTestReq();
        wrong.setDbType(GoviewDataSourceTypeEnum.MYSQL);
        wrong.setJdbcUrl(externalUrl);
        wrong.setUsername(externalUser);
        wrong.setPassword(this.encryptPassword("wrong-password"));
        wrong.setPoolSize(1);
        wrong.setQueryTimeout(5);
        wrong.setStatus(DisEnableStatusEnum.ENABLE);

        var failed = this
            .execute(TENANT_ID, () -> dataSourceService.testConnection(wrong, TENANT_ID));
        assertThat(failed.success()).isFalse();
        assertThat(failed.message()).isEqualTo("账号或密码错误");
    }

    @Test
    void shouldPreviewRowsAndColumns() {
        GoviewDatasetPreviewResp preview = this.execute(TENANT_ID, () -> datasetService
            .preview(datasetId, Map.of("minAmount", 100), TENANT_ID));

        assertThat(preview.getColumns()).extracting(GoviewDatasetPreviewResp.Column::name)
            .containsExactly("region", "amount");
        assertThat(preview.getRows()).hasSize(2);
        assertThat(preview.getRows().get(0)).containsEntry("region", "华北");
        assertThat(preview.getTruncated()).isFalse();
    }

    @Test
    void shouldReturnColumnsForEmptyResult() {
        GoviewDatasetPreviewResp preview = this.execute(TENANT_ID, () -> datasetService
            .preview(datasetId, Map.of("minAmount", 10000), TENANT_ID));

        assertThat(preview.getColumns()).hasSize(2);
        assertThat(preview.getRows()).isEmpty();
    }

    @Test
    void shouldTruncateRowsAtMaxRows() {
        GoviewDatasetPreviewResp preview = this.execute(TENANT_ID, () -> datasetService
            .preview(limitedDatasetId, Map.of("minAmount", 0), TENANT_ID));

        assertThat(preview.getRows()).hasSize(10);
        assertThat(preview.getTruncated()).isTrue();
    }

    @Test
    void shouldTimeoutSlowQuery() {
        GoviewDatasetReq slow = this.datasetRequest("it_slow_" + System.nanoTime(),
            "SELECT COUNT(*) FROM information_schema.columns a, information_schema.columns b, "
                + "information_schema.columns c, information_schema.columns d");
        slow.setParams(List.of());
        Long slowDatasetId = this.execute(TENANT_ID, () -> datasetService.create(slow,
            TENANT_ID, USER_ID));
        try {
            Instant start = Instant.now();
            assertThatThrownBy(() -> this.execute(TENANT_ID, () -> datasetService
                .preview(slowDatasetId, Map.of(), TENANT_ID))).isInstanceOf(GoviewException.class)
                .hasMessageContaining("查询超时");
            assertThat(Duration.between(start, Instant.now()).toMillis()).isLessThan(5000);
        } finally {
            jdbcTemplate.update("DELETE FROM goview_dataset WHERE id = ?", slowDatasetId);
        }
    }

    @Test
    void shouldReturn404ForCrossTenantDataset() {
        GoviewException exception = assertThrows(GoviewException.class, () -> this
            .execute(999L,
                () -> datasetService.preview(datasetId, Map.of("minAmount", 100), 999L)));

        assertThat(exception.getHttpStatus()).isEqualTo(404);
    }

    @Test
    void shouldRejectRuntimeWhenDataSourceDisabled() {
        GoviewPrincipal principal =
            new GoviewPrincipal(USER_ID, TENANT_ID, GoviewScope.DESIGN, null);
        GoviewDataSourceUpdateReq update = this.dataSourceUpdateRequest();
        update.setStatus(DisEnableStatusEnum.DISABLE);
        this.execute(TENANT_ID, () -> dataSourceService.update(update, TENANT_ID, USER_ID));

        GoviewException exception = assertThrows(GoviewException.class, () -> this
            .execute(TENANT_ID, () -> datasetService
                .executeRuntime(datasetCode, Map.of("minAmount", 100), principal)));
        assertThat(exception.getHttpStatus()).isEqualTo(403);

        update.setStatus(DisEnableStatusEnum.ENABLE);
        this.execute(TENANT_ID, () -> dataSourceService.update(update, TENANT_ID, USER_ID));
        assertThat(this.execute(TENANT_ID, () -> datasetService
            .executeRuntime(datasetCode, Map.of("minAmount", 100), principal))).hasSize(2);
    }

    @Test
    void shouldRejectDeletingReferencedDataSource() {
        GoviewException exception = assertThrows(GoviewException.class, () -> this
            .execute(TENANT_ID, () -> dataSourceService.delete(dataSourceId, TENANT_ID, USER_ID)));

        assertThat(exception.getMessage()).contains("2 个数据集");
    }

    @Test
    void shouldReturnGoViewEnvelopeFromRuntimeHttp() throws Exception {
        MvcResult result = mockMvc.perform(this.get("/goview/runtime/dataset/" + datasetCode,
            this.designToken(TENANT_ID)).param("minAmount", "100")).andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat((Integer) JsonPath.read(body, "$.code")).isEqualTo(200);
        assertThat((String) JsonPath.read(body, "$.message")).isEmpty();
        assertThat((List<?>) JsonPath.read(body, "$.data")).hasSize(2);
        assertThat((String) JsonPath.read(body, "$.data[0].region")).isEqualTo("华北");

        MvcResult otherTenant = mockMvc.perform(this.get("/goview/runtime/dataset/" + datasetCode,
            this.designToken(999L))).andReturn();
        assertThat(otherTenant.getResponse().getStatus()).isEqualTo(404);
    }

    @Test
    void shouldRejectExpiredRuntimeToken() throws Exception {
        MvcResult result = mockMvc.perform(this.get("/goview/runtime/dataset/" + datasetCode, this
            .expiredToken(TENANT_ID))).andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(401);
        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat((Integer) JsonPath.read(body, "$.code")).isEqualTo(401);
    }

    @Test
    void shouldRejectRuntimePostForViewScope() throws Exception {
        MvcResult result = mockMvc.perform(MockMvcRequestBuilders
            .post("/goview/runtime/dataset/" + datasetCode)
            .header(AUTHORIZATION, "Bearer " + this.viewToken(TENANT_ID))
            .contentType("application/json")
            .content("{\"minAmount\":100}")).andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(403);
    }

    @Test
    void shouldUpdateDatasetWithPathIdOnly() throws Exception {
        String updatedName = "IT 数据集-修改后";
        GoviewDatasetReq body = this.datasetRequest(datasetCode,
            "SELECT region, amount FROM " + EXTERNAL_TABLE
                + " WHERE amount >= :minAmount ORDER BY amount");
        body.setName(updatedName);
        body.setMaxRows(7);
        String json = objectMapper.writeValueAsString(body);
        assertThat(json).as("修改请求体不应携带 id").doesNotContain("\"id\":");

        MvcResult result = this.putJson("/goview/admin/datasets/" + datasetId, json);

        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        assertThat((String) JsonPath.read(result.getResponse().getContentAsString(), "$.code"))
            .isEqualTo("0");
        Map<String, Object> stored = jdbcTemplate.queryForMap(
            "SELECT name, max_rows FROM goview_dataset WHERE id = ?", datasetId);
        assertThat(stored.get("name")).isEqualTo(updatedName);
        assertThat(((Number) stored.get("max_rows")).intValue()).isEqualTo(7);
    }

    @Test
    void shouldUpdateDataSourceWithPathIdOnly() throws Exception {
        String updatedName = "IT 外部销售库-修改后";
        GoviewDataSourceReq body = new GoviewDataSourceReq();
        body.setName(updatedName);
        body.setCode("it_ext_sales");
        body.setDbType(GoviewDataSourceTypeEnum.MYSQL);
        body.setJdbcUrl(externalUrl);
        body.setUsername(externalUser);
        body.setPassword(null);
        body.setPoolSize(3);
        body.setQueryTimeout(2);
        body.setStatus(DisEnableStatusEnum.ENABLE);
        String json = objectMapper.writeValueAsString(body);
        assertThat(json).as("修改请求体不应携带 id").doesNotContain("\"id\":");

        MvcResult result = this
            .putJson("/goview/admin/datasources/" + dataSourceId, json);

        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        assertThat((String) JsonPath.read(result.getResponse().getContentAsString(), "$.code"))
            .isEqualTo("0");
        String storedPassword = jdbcTemplate.queryForObject(
            "SELECT password FROM goview_datasource WHERE id = ?", String.class, dataSourceId);
        Map<String, Object> stored = jdbcTemplate.queryForMap(
            "SELECT name, pool_size, password FROM goview_datasource WHERE id = ?", dataSourceId);
        assertThat(stored.get("name")).isEqualTo(updatedName);
        assertThat(((Number) stored.get("pool_size")).intValue()).isEqualTo(3);
        assertThat(stored.get("password")).as("留空密码不应覆盖已存密码").isEqualTo(storedPassword);
    }

    private void prepareExternalDatabase() {
        jdbcTemplate.execute("DROP TABLE IF EXISTS " + EXTERNAL_TABLE);
        jdbcTemplate.execute("CREATE TABLE " + EXTERNAL_TABLE
            + " (id bigint primary key auto_increment, region varchar(32) not null, "
            + "amount int not null)");
        List<Object[]> rows = new ArrayList<>();
        rows.add(new Object[] {"华东", 50});
        rows.add(new Object[] {"华北", 100});
        rows.add(new Object[] {"华南", 200});
        for (int i = 1; i <= 9; i++) {
            rows.add(new Object[] {"测试" + i, i});
        }
        jdbcTemplate.batchUpdate("INSERT INTO " + EXTERNAL_TABLE
            + " (region, amount) VALUES (?, ?)", rows);
        String configuredUrl = environment.getProperty("spring.datasource.url", "");
        Matcher matcher = MYSQL_URL_PATTERN.matcher(configuredUrl);
        if (!matcher.find()) {
            throw new IllegalStateException("无法解析测试数据库地址：" + configuredUrl);
        }
        String host = "localhost".equalsIgnoreCase(matcher.group(1)) ? "127.0.0.1" : matcher
            .group(1);
        externalUrl = "jdbc:mysql://" + host + ":" + matcher.group(2) + "/" + matcher.group(3)
            + "?allowPublicKeyRetrieval=true";
        externalUser = environment.getProperty("spring.datasource.username", "root");
        externalPassword = environment.getProperty("spring.datasource.password", "123456");
    }

    private void createDataSourceAndDatasets() {
        GoviewDataSourceReq dataSourceReq = new GoviewDataSourceReq();
        dataSourceReq.setName("IT 外部销售库");
        dataSourceReq.setCode("it_ext_sales");
        dataSourceReq.setDbType(GoviewDataSourceTypeEnum.MYSQL);
        dataSourceReq.setJdbcUrl(externalUrl);
        dataSourceReq.setUsername(externalUser);
        dataSourceReq.setPassword(this.encryptPassword(externalPassword));
        dataSourceReq.setPoolSize(2);
        dataSourceReq.setQueryTimeout(2);
        dataSourceReq.setStatus(DisEnableStatusEnum.ENABLE);
        dataSourceId = this
            .execute(TENANT_ID, () -> dataSourceService.create(dataSourceReq, TENANT_ID, USER_ID));

        datasetCode = "it_sales_" + System.nanoTime();
        GoviewDatasetReq datasetReq = this.datasetRequest(datasetCode,
            "SELECT region, amount FROM " + EXTERNAL_TABLE
                + " WHERE amount >= :minAmount ORDER BY amount");
        datasetReq.setMaxRows(10);
        datasetId = this
            .execute(TENANT_ID, () -> datasetService.create(datasetReq, TENANT_ID, USER_ID));

        limitedDatasetCode = "it_limited_" + System.nanoTime();
        GoviewDatasetReq limited = this.datasetRequest(limitedDatasetCode,
            "SELECT region, amount FROM " + EXTERNAL_TABLE
                + " WHERE amount >= :minAmount ORDER BY amount");
        limited.setMaxRows(10);
        limitedDatasetId = this
            .execute(TENANT_ID, () -> datasetService.create(limited, TENANT_ID, USER_ID));
    }

    private GoviewDatasetReq datasetRequest(String code, String sql) {
        GoviewDatasetReq req = new GoviewDatasetReq();
        req.setDatasourceId(dataSourceId);
        req.setCode(code);
        req.setName("IT 数据集");
        req.setSqlText(sql);
        GoviewDatasetParamReq param = new GoviewDatasetParamReq();
        param.setName("minAmount");
        param.setType("number");
        param.setRequired(true);
        req.setParams(List.of(param));
        req.setMaxRows(10);
        req.setCacheSeconds(0);
        req.setStatus(DisEnableStatusEnum.ENABLE);
        return req;
    }

    private GoviewDataSourceUpdateReq dataSourceUpdateRequest() {
        GoviewDataSourceUpdateReq req = new GoviewDataSourceUpdateReq();
        req.setId(dataSourceId);
        req.setName("IT 外部销售库");
        req.setCode("it_ext_sales");
        req.setDbType(GoviewDataSourceTypeEnum.MYSQL);
        req.setJdbcUrl(externalUrl);
        req.setUsername(externalUser);
        req.setPassword(null);
        req.setPoolSize(2);
        req.setQueryTimeout(2);
        req.setStatus(DisEnableStatusEnum.ENABLE);
        return req;
    }

    private void prepareMockMvc() {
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

    private void loginAdmin() {
        adminSessionId = "it-admin-" + System.nanoTime();
        SaTokenContextMockUtil.setMockContext();
        try {
            StpUtil.login(USER_ID, new SaLoginParameter().setTimeout(1800)
                .setIsConcurrent(true)
                .setMaxLoginCount(-1)
                .setExtraData(Map.of(AuthSessionConstants.SESSION_ID_CLAIM, adminSessionId,
                    "tenantId", TENANT_ID,
                    "clientId", "it-client")));
            adminToken = StpUtil.getTokenValue();
            UserContext context = new UserContext();
            context.setId(USER_ID);
            context.setUsername("admin");
            context.setTenantId(TENANT_ID);
            context.setClientId("it-client");
            context.setPermissions(Set.of("report:goview:dataset:edit",
                "report:goview:datasource:edit"));
            context.setRoleCodes(Set.of("super_admin"));
            UserContextHolder.setContext(context);
        } finally {
            SaTokenContextMockUtil.clearContext();
        }
    }

    private MvcResult putJson(String path, String body) throws Exception {
        accessSessionCache.markValid(adminSessionId);
        return mockMvc.perform(MockMvcRequestBuilders.put(path)
            .header(AUTHORIZATION, "Bearer " + adminToken)
            .header(TENANT_HEADER, String.valueOf(TENANT_ID))
            .contentType(MediaType.APPLICATION_JSON)
            .content(body)).andReturn();
    }

    private String designToken(long tenantId) {
        return tokenService.issue(new GoviewPrincipal(USER_ID, tenantId, GoviewScope.DESIGN, null));
    }

    private String viewToken(long tenantId) {
        return tokenService.issue(new GoviewPrincipal(USER_ID, tenantId, GoviewScope.VIEW, null));
    }

    private String expiredToken(long tenantId) throws Exception {
        String secret = environment.getProperty("sa-token.jwt-secret-key");
        Constructor<GoviewTokenService> constructor = GoviewTokenService.class
            .getDeclaredConstructor(String.class, Duration.class, Clock.class);
        constructor.setAccessible(true);
        GoviewTokenService expiredService = constructor.newInstance(secret, Duration.ofMinutes(15),
            Clock.offset(Clock.systemUTC(), Duration.ofHours(-1)));
        return expiredService
            .issue(new GoviewPrincipal(USER_ID, tenantId, GoviewScope.DESIGN, null));
    }

    private String encryptPassword(String plainText) {
        String publicKey = environment.getProperty("continew-starter.encrypt.field.public-key");
        byte[] encryptedBytes =
            SecureUtil.rsa(null, publicKey).encrypt(plainText, KeyType.PublicKey);
        return Base64.getEncoder().encodeToString(encryptedBytes);
    }

    private void execute(long tenantId, Runnable runnable) {
        TenantUtils.execute(tenantId, runnable);
    }

    @SuppressWarnings("unchecked")
    private <T> T execute(long tenantId, Supplier<T> supplier) {
        Object[] holder = new Object[1];
        TenantUtils.execute(tenantId, () -> holder[0] = supplier.get());
        return (T) holder[0];
    }

    private MockHttpServletRequestBuilder get(String path, String token) {
        return MockMvcRequestBuilders.get(path).header(AUTHORIZATION, "Bearer " + token);
    }
}

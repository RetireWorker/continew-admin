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
import cn.dev33.satoken.stp.parameter.SaLoginParameter;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.ObjectMapper;
import top.continew.admin.common.context.UserContext;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.admin.goview.model.req.GoviewCategoryCreateReq;
import top.continew.admin.goview.service.GoviewCategoryService;
import top.continew.admin.it.BaseIntegrationTest;
import top.continew.starter.auth.refresh.token.api.AuthSessionConstants;
import top.continew.starter.auth.refresh.token.support.AccessSessionCache;
import top.continew.starter.extension.tenant.util.TenantUtils;

import jakarta.servlet.Filter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * GoView 分类管理 HTTP 层集成测试
 *
 * <p>
 * 经真实 Spring MVC 消息转换器验证分类树、创建、修改、删除四个端点均返回可被前端解析的统一
 * JSON 信封，并锁定雪花 ID 以字符串返回的契约。
 * </p>
 *
 * @author wyf
 * @since 5.0.0
 */
class GoviewCategoryHttpIntegrationTest extends BaseIntegrationTest {

    private static final Long TENANT_ID = 0L;
    private static final Long USER_ID = 1L;
    private static final String AUTHORIZATION = "Authorization";
    private static final String TENANT_HEADER = "X-Tenant-Id";
    private static final String CATEGORIES_PATH = "/goview/admin/categories";

    @Autowired
    private GoviewCategoryService categoryService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private AccessSessionCache accessSessionCache;

    private MockMvc mockMvc;
    private String adminToken;
    private String adminSessionId;
    private final List<Long> categoryIds = new ArrayList<>();

    @BeforeEach
    void setUp() {
        this.prepareMockMvc();
        this.loginAdmin();
    }

    @AfterEach
    void cleanUp() {
        if (adminSessionId != null) {
            accessSessionCache.invalidate(adminSessionId);
        }
        categoryIds
            .forEach(id -> jdbcTemplate.update("DELETE FROM goview_category WHERE id = ?", id));
    }

    @Test
    void createShouldReturnApiResponseEnvelopeWithStringId() throws Exception {
        String name = "HTTP分类" + System.nanoTime();

        MvcResult result = this.perform(MockMvcRequestBuilders.post(CATEGORIES_PATH)
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(Map.of("bizType", "report", "name", name))));

        this.assertEnvelope(result);
        Object data = JsonPath.parse(this.body(result)).read("$.data");
        assertThat(data).as("分类 ID 必须以字符串返回，避免雪花 ID 在前端丢失精度")
            .isInstanceOf(String.class);

        Long categoryId = Long.valueOf((String) data);
        categoryIds.add(categoryId);
        assertThat(jdbcTemplate.queryForObject(
            "SELECT name FROM goview_category WHERE id = ?", String.class, categoryId))
            .isEqualTo(name);
    }

    @Test
    void treeUpdateAndDeleteShouldReturnApiResponseEnvelope() throws Exception {
        Long categoryId = this.createCategory("HTTP分类" + System.nanoTime());

        MvcResult tree = this.perform(MockMvcRequestBuilders.get(CATEGORIES_PATH)
            .queryParam("bizType", "report"));
        this.assertEnvelope(tree);
        List<Map<String, Object>> nodes = JsonPath.parse(this.body(tree)).read("$.data");
        Map<String, Object> node = nodes.stream()
            .filter(item -> String.valueOf(categoryId).equals(item.get("id")))
            .findFirst()
            .orElseThrow();
        assertThat(node.get("id")).isInstanceOf(String.class);
        assertThat(node.get("parentId")).isEqualTo("0");

        String updatedName = "HTTP分类修改" + System.nanoTime();
        MvcResult update = this.perform(MockMvcRequestBuilders
            .put(CATEGORIES_PATH + "/" + categoryId)
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(Map.of("name", updatedName))));
        this.assertEnvelope(update);
        assertThat(jdbcTemplate.queryForObject(
            "SELECT name FROM goview_category WHERE id = ?", String.class, categoryId))
            .isEqualTo(updatedName);

        MvcResult delete = this.perform(MockMvcRequestBuilders
            .delete(CATEGORIES_PATH + "/" + categoryId));
        this.assertEnvelope(delete);
        assertThat(jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM goview_category WHERE id = ? AND deleted = 0", Long.class,
            categoryId))
            .isZero();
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
        adminSessionId = "it-goview-category-" + System.nanoTime();
        SaTokenContextMockUtil.setMockContext();
        try {
            StpUtil.login(USER_ID, new SaLoginParameter().setTimeout(1800)
                .setIsConcurrent(true)
                .setMaxLoginCount(-1)
                .setExtraData(Map.of(AuthSessionConstants.SESSION_ID_CLAIM, adminSessionId,
                    "tenantId", TENANT_ID, "clientId", "it-client")));
            adminToken = StpUtil.getTokenValue();
            UserContext context = new UserContext();
            context.setId(USER_ID);
            context.setUsername("admin");
            context.setTenantId(TENANT_ID);
            context.setClientId("it-client");
            context.setPermissions(Set.of("report:goview:list", "report:goview:category:create",
                "report:goview:category:update", "report:goview:category:delete"));
            context.setRoleCodes(Set.of("super_admin"));
            UserContextHolder.setContext(context);
        } finally {
            SaTokenContextMockUtil.clearContext();
        }
    }

    private Long createCategory(String name) {
        GoviewCategoryCreateReq req = new GoviewCategoryCreateReq();
        req.setBizType("report");
        req.setName(name);
        Object[] holder = new Object[1];
        TenantUtils.execute(TENANT_ID,
            () -> holder[0] = categoryService.create(req, TENANT_ID, USER_ID));
        Long categoryId = (Long) holder[0];
        categoryIds.add(categoryId);
        return categoryId;
    }

    private MvcResult perform(AbstractMockHttpServletRequestBuilder<?> request) throws Exception {
        accessSessionCache.markValid(adminSessionId);
        return mockMvc.perform(request
            .header(AUTHORIZATION, "Bearer " + adminToken)
            .header(TENANT_HEADER, String.valueOf(TENANT_ID))).andReturn();
    }

    private void assertEnvelope(MvcResult result) throws Exception {
        String body = this.body(result);
        assertThat(result.getResponse().getStatus()).as("响应：%s", body).isEqualTo(200);
        assertThat(result.getResponse().getContentType())
            .as("响应：%s", body)
            .startsWith(MediaType.APPLICATION_JSON_VALUE);
        assertThat((Boolean) JsonPath.parse(body).read("$.success")).as("响应：%s", body)
            .isTrue();
        assertThat((String) JsonPath.parse(body).read("$.code")).as("响应：%s", body)
            .isEqualTo("0");
        assertThat((String) JsonPath.parse(body).read("$.msg")).as("响应：%s", body).isNotBlank();
        Map<String, Object> envelope = JsonPath.parse(body).read("$");
        assertThat(envelope).containsKeys("success", "code", "msg", "data");
    }

    private String body(MvcResult result) throws Exception {
        return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }
}

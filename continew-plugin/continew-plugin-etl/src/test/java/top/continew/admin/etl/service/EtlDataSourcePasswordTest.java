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

package top.continew.admin.etl.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import cn.crane4j.core.support.OperateTemplate;
import cn.hutool.crypto.SecureUtil;
import cn.hutool.crypto.asymmetric.KeyType;
import cn.hutool.extra.spring.SpringUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.support.StaticApplicationContext;
import org.springframework.core.env.MapPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import top.continew.admin.common.config.RsaProperties;
import top.continew.admin.etl.config.EtlPluginProperties;
import top.continew.admin.etl.enums.EtlDbTypeEnum;
import top.continew.admin.etl.mapper.EtlDataSourceMapper;
import top.continew.admin.etl.mapper.EtlJobMapper;
import top.continew.admin.etl.mapper.EtlSqlHistoryMapper;
import top.continew.admin.etl.model.entity.EtlDataSourceDO;
import top.continew.admin.etl.model.req.EtlDataSourceReq;
import top.continew.admin.etl.model.resp.EtlDataSourceResp;
import top.continew.admin.etl.service.impl.EtlDataSourceServiceImpl;
import top.continew.admin.etl.util.EtlSecretUtils;
import top.continew.starter.core.exception.BadRequestException;
import top.continew.starter.data.service.impl.ServiceImpl;

import jakarta.validation.Validator;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;
import java.util.Map;

/**
 * ETL 数据源密码 RSA 加密传输测试
 *
 * @author continew
 * @since 5.0.0
 */
class EtlDataSourcePasswordTest {

    /**
     * 测试用 RSA 公钥（Base64）
     */
    private static final String PUBLIC_KEY;

    /**
     * 测试用 RSA 私钥（Base64）
     */
    private static final String PRIVATE_KEY;

    static {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            KeyPair keyPair = generator.generateKeyPair();
            Base64.Encoder encoder = Base64.getEncoder();
            PUBLIC_KEY = encoder.encodeToString(keyPair.getPublic().getEncoded());
            PRIVATE_KEY = encoder.encodeToString(keyPair.getPrivate().getEncoded());
            // RsaProperties 通过 SpringUtil 读取密钥，单测无 Spring 上下文时需先注入测试密钥对；
            // ValidationUtils 初始化还依赖 jakarta.validation.Validator Bean
            StaticApplicationContext context = new StaticApplicationContext();
            context.getEnvironment()
                .getPropertySources()
                .addFirst(new MapPropertySource("rsa-test", Map
                    .of("continew-starter.encrypt.field.public-key",
                        PUBLIC_KEY,
                        "continew-starter.encrypt.field.private-key",
                        PRIVATE_KEY)));
            context.getBeanFactory().registerSingleton("validator", mock(Validator.class));
            // 响应组装 fill 依赖 Crane4j 操作模板组件
            context.getBeanFactory()
                .registerSingleton("operateTemplate", mock(OperateTemplate.class));
            new SpringUtil().setApplicationContext(context);
        } catch (Exception e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private final EtlDataSourceMapper dataSourceMapper = mock(EtlDataSourceMapper.class);

    private final EtlDataSourceServiceImpl service = new EtlDataSourceServiceImpl(mock(
        EtlSqlHistoryMapper.class), mock(EtlJobMapper.class), new EtlPluginProperties());

    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void injectBaseMapper() throws Exception {
        Field baseMapperField = ServiceImpl.class.getDeclaredField("baseMapper");
        baseMapperField.setAccessible(true);
        baseMapperField.set(service, dataSourceMapper);
        // getById 会按 mapper 探测实体类型，Mock 不具备 MyBatis 代理元数据，需直接注入缓存字段
        Field mapperClassField = ServiceImpl.class.getDeclaredField("mapperClass");
        mapperClassField.setAccessible(true);
        mapperClassField.set(service, EtlDataSourceMapper.class);
        Field entityClassField = ServiceImpl.class.getDeclaredField("entityClass");
        entityClassField.setAccessible(true);
        entityClassField.set(service, EtlDataSourceDO.class);
    }

    @Test
    @DisplayName("密文密码经新增前置处理后回填为明文")
    void shouldDecryptCipherBeforeCreate() {
        EtlDataSourceReq req = jdbcReq(encrypt("db-password"));

        service.beforeCreate(req);

        assertEquals("db-password", req.getPassword());
    }

    @Test
    @DisplayName("明文密码按非法密文拒绝，不保留明文通道")
    void shouldRejectPlaintextPassword() {
        EtlDataSourceReq req = jdbcReq("plain-text-password");

        BadRequestException exception = assertThrows(BadRequestException.class,
            () -> service.beforeCreate(req));

        assertTrue(exception.getMessage().contains("数据源密码解密失败"));
    }

    @Test
    @DisplayName("非法密文拒绝并给出明确提示")
    void shouldRejectMalformedCipher() {
        EtlDataSourceReq req = jdbcReq("this-is-not-a-rsa-cipher");

        BadRequestException exception = assertThrows(BadRequestException.class,
            () -> service.beforeCreate(req));

        assertTrue(exception.getMessage().contains("请使用加密方式提交"));
    }

    @Test
    @DisplayName("修改时密码留空不触发解密，保留库中原密码")
    void shouldKeepOldPasswordWhenUpdatePasswordBlank() {
        EtlDataSourceDO oldEntity = new EtlDataSourceDO();
        oldEntity.setId(1L);
        oldEntity.setPassword("old-secret");
        when(dataSourceMapper.selectById(1L)).thenReturn(oldEntity);
        EtlDataSourceReq req = jdbcReq("");

        service.update(req, 1L);

        assertEquals("old-secret", req.getPassword());
        ArgumentCaptor<EtlDataSourceDO> captor = ArgumentCaptor.forClass(EtlDataSourceDO.class);
        verify(dataSourceMapper).updateById(captor.capture());
        assertEquals("old-secret", captor.getValue().getPassword());
    }

    @Test
    @DisplayName("修改时密文密码解密后落库明文")
    void shouldDecryptCipherOnUpdate() {
        EtlDataSourceDO oldEntity = new EtlDataSourceDO();
        oldEntity.setId(1L);
        oldEntity.setPassword("old-secret");
        when(dataSourceMapper.selectById(1L)).thenReturn(oldEntity);
        EtlDataSourceReq req = jdbcReq(encrypt("new-secret"));

        service.update(req, 1L);

        assertEquals("new-secret", req.getPassword());
        ArgumentCaptor<EtlDataSourceDO> captor = ArgumentCaptor.forClass(EtlDataSourceDO.class);
        verify(dataSourceMapper).updateById(captor.capture());
        assertEquals("new-secret", captor.getValue().getPassword());
    }

    @Test
    @DisplayName("扩展配置中 password 与 saslPassword 密文解密，其余键原样保留")
    void shouldDecryptExtConfigPasswords() throws Exception {
        String extConfigJson = "{\"host\":\"127.0.0.1\",\"port\":5672,\"username\":\"guest\","
            + "\"password\":\"" + encrypt("rabbit-secret")
            + "\",\"saslPassword\":\"" + encrypt("kafka-secret")
            + "\",\"queue\":\"etl-queue\"}";
        EtlDataSourceReq req = nonJdbcReq(EtlDbTypeEnum.RABBITMQ, extConfigJson);

        service.beforeCreate(req);

        JsonNode root = objectMapper.readTree(req.getExtConfigJson());
        assertEquals("rabbit-secret", root.path("password").asText());
        assertEquals("kafka-secret", root.path("saslPassword").asText());
        assertEquals("127.0.0.1", root.path("host").asText());
        assertEquals(5672, root.path("port").asInt());
        assertEquals("guest", root.path("username").asText());
        assertEquals("etl-queue", root.path("queue").asText());
    }

    @Test
    @DisplayName("扩展配置嵌套对象与数组对象的别名密码键密文解密")
    void shouldDecryptNestedAndArrayAliasPasswords() throws Exception {
        String extConfigJson = "{\"mysql\":{\"pwd\":\"" + encrypt("nested-pwd-secret")
            + "\",\"user\":\"mysql-user\"},\"connections\":[{\"passwd\":\""
            + encrypt("array-passwd-secret") + "\",\"saslPassword\":\""
            + encrypt("array-sasl-secret") + "\",\"name\":\"primary\"}]}";
        EtlDataSourceReq req = nonJdbcReq(EtlDbTypeEnum.RABBITMQ, extConfigJson);

        service.beforeCreate(req);

        JsonNode root = objectMapper.readTree(req.getExtConfigJson());
        assertEquals("nested-pwd-secret", root.path("mysql").path("pwd").asText());
        assertEquals("mysql-user", root.path("mysql").path("user").asText());
        assertEquals("array-passwd-secret", root.path("connections").get(0)
            .path("passwd").asText());
        assertEquals("array-sasl-secret", root.path("connections").get(0)
            .path("saslPassword").asText());
        assertEquals("primary", root.path("connections").get(0).path("name").asText());
    }

    @Test
    @DisplayName("扩展配置中的明文密码按非法密文拒绝")
    void shouldRejectPlaintextExtConfigPassword() {
        EtlDataSourceReq req = nonJdbcReq(EtlDbTypeEnum.RABBITMQ,
            "{\"host\":\"127.0.0.1\",\"password\":\"plain-rabbit-secret\"}");

        BadRequestException exception = assertThrows(BadRequestException.class,
            () -> service.beforeCreate(req));

        assertTrue(exception.getMessage().contains("扩展配置字段 [password] 密码解密失败"));
    }

    @Test
    @DisplayName("扩展配置非法 JSON 拒绝并给出明确提示")
    void shouldRejectInvalidExtConfigJson() {
        EtlDataSourceReq req = nonJdbcReq(EtlDbTypeEnum.RABBITMQ, "not-a-json");

        BadRequestException exception = assertThrows(BadRequestException.class,
            () -> service.beforeCreate(req));

        assertTrue(exception.getMessage().contains("扩展配置 JSON 解析失败"));
    }

    @Test
    @DisplayName("详情响应脱敏扩展配置密码，库内实体保持明文")
    void shouldMaskExtConfigPasswordsInResponse() throws Exception {
        String plainExtConfigJson = "{\"host\":\"127.0.0.1\",\"password\":\"db-plain\","
            + "\"saslPassword\":\"db-sasl\",\"queue\":\"etl-queue\"}";
        EtlDataSourceDO entity = new EtlDataSourceDO();
        entity.setExtConfigJson(plainExtConfigJson);
        EtlDataSourceResp resp = new EtlDataSourceResp();
        resp.setExtConfigJson(plainExtConfigJson);

        invokeFill(resp);

        JsonNode root = objectMapper.readTree(resp.getExtConfigJson());
        assertEquals(EtlSecretUtils.MASK, root.path("password").asText());
        assertEquals(EtlSecretUtils.MASK, root.path("saslPassword").asText());
        assertEquals("127.0.0.1", root.path("host").asText());
        assertEquals("etl-queue", root.path("queue").asText());
        assertEquals(plainExtConfigJson, entity.getExtConfigJson());
    }

    @Test
    @DisplayName("响应脱敏递归处理嵌套密码键并保留掩码语义")
    void shouldMaskNestedPasswordsInResponseAndKeepMaskSemantics() throws Exception {
        String plainExtConfigJson = "{\"mysql\":{\"pwd\":\"nested-plain\",\"user\":\"mysql-user\"},"
            + "\"connections\":[{\"passwd\":\"array-plain\",\"saslPassword\":\"array-sasl\","
            + "\"name\":\"primary\"}]}";
        EtlDataSourceResp resp = new EtlDataSourceResp();
        resp.setExtConfigJson(plainExtConfigJson);

        invokeFill(resp);

        JsonNode root = objectMapper.readTree(resp.getExtConfigJson());
        assertEquals(EtlSecretUtils.MASK, root.path("mysql").path("pwd").asText());
        assertEquals("mysql-user", root.path("mysql").path("user").asText());
        assertEquals(EtlSecretUtils.MASK, root.path("connections").get(0).path("passwd").asText());
        assertEquals(EtlSecretUtils.MASK, root.path("connections").get(0)
            .path("saslPassword").asText());
        assertEquals("primary", root.path("connections").get(0).path("name").asText());

        EtlDataSourceDO oldEntity = new EtlDataSourceDO();
        oldEntity.setId(1L);
        oldEntity.setPassword("old-secret");
        oldEntity.setExtConfigJson(plainExtConfigJson);
        when(dataSourceMapper.selectById(1L)).thenReturn(oldEntity);
        EtlDataSourceReq req = nonJdbcReq(EtlDbTypeEnum.RABBITMQ, resp.getExtConfigJson());

        service.update(req, 1L);

        JsonNode persisted = objectMapper.readTree(req.getExtConfigJson());
        assertEquals("nested-plain", persisted.path("mysql").path("pwd").asText());
        assertEquals("array-plain", persisted.path("connections").get(0).path("passwd").asText());
        assertEquals("array-sasl", persisted.path("connections").get(0)
            .path("saslPassword").asText());
        assertEquals(plainExtConfigJson, oldEntity.getExtConfigJson());
    }

    @Test
    @DisplayName("嵌套同名密码键按路径各自沿用旧值")
    void shouldKeepOldPasswordByPathWhenNestedKeysShareName() throws Exception {
        EtlDataSourceDO oldEntity = new EtlDataSourceDO();
        oldEntity.setId(1L);
        oldEntity.setPassword("old-secret");
        oldEntity
            .setExtConfigJson("{\"source\":{\"password\":\"source-old\",\"host\":\"source-host\"},"
                + "\"sink\":{\"password\":\"sink-old\",\"host\":\"sink-host\"}}");
        when(dataSourceMapper.selectById(1L)).thenReturn(oldEntity);
        EtlDataSourceReq req = nonJdbcReq(EtlDbTypeEnum.RABBITMQ,
            "{\"source\":{\"password\":\"" + EtlSecretUtils.MASK + "\",\"host\":\"source-new\"},"
                + "\"sink\":{\"password\":\"" + EtlSecretUtils.MASK + "\",\"host\":\"sink-new\"}}");

        service.update(req, 1L);

        JsonNode root = objectMapper.readTree(req.getExtConfigJson());
        assertEquals("source-old", root.path("source").path("password").asText());
        assertEquals("sink-old", root.path("sink").path("password").asText());
        assertEquals("source-new", root.path("source").path("host").asText());
        assertEquals("sink-new", root.path("sink").path("host").asText());
    }

    @Test
    @DisplayName("修改传掩码时沿用旧扩展配置密码，库内落库为明文")
    void shouldKeepOldExtConfigPasswordWhenMasked() throws Exception {
        EtlDataSourceDO oldEntity = new EtlDataSourceDO();
        oldEntity.setId(1L);
        oldEntity.setPassword("old-secret");
        oldEntity.setExtConfigJson("{\"host\":\"old-host\",\"password\":\"old-plain\","
            + "\"saslPassword\":\"old-sasl\"}");
        when(dataSourceMapper.selectById(1L)).thenReturn(oldEntity);
        EtlDataSourceReq req = nonJdbcReq(EtlDbTypeEnum.RABBITMQ,
            "{\"host\":\"new-host\",\"password\":\"" + EtlSecretUtils.MASK
                + "\",\"saslPassword\":\"" + EtlSecretUtils.MASK + "\"}");

        service.update(req, 1L);

        JsonNode root = objectMapper.readTree(req.getExtConfigJson());
        assertEquals("old-plain", root.path("password").asText());
        assertEquals("old-sasl", root.path("saslPassword").asText());
        assertEquals("new-host", root.path("host").asText());
        ArgumentCaptor<EtlDataSourceDO> captor = ArgumentCaptor.forClass(EtlDataSourceDO.class);
        verify(dataSourceMapper).updateById(captor.capture());
        JsonNode persisted = objectMapper.readTree(captor.getValue().getExtConfigJson());
        assertEquals("old-plain", persisted.path("password").asText());
    }

    @Test
    @DisplayName("修改传真实密文时替换扩展配置密码，缺失键沿用旧值")
    void shouldReplaceExtConfigPasswordWhenCipherProvided() throws Exception {
        EtlDataSourceDO oldEntity = new EtlDataSourceDO();
        oldEntity.setId(1L);
        oldEntity.setPassword("old-secret");
        oldEntity.setExtConfigJson("{\"host\":\"old-host\",\"password\":\"old-plain\","
            + "\"saslPassword\":\"old-sasl\"}");
        when(dataSourceMapper.selectById(1L)).thenReturn(oldEntity);
        EtlDataSourceReq req = nonJdbcReq(EtlDbTypeEnum.RABBITMQ,
            "{\"host\":\"new-host\",\"password\":\"" + encrypt("new-plain") + "\"}");

        service.update(req, 1L);

        JsonNode root = objectMapper.readTree(req.getExtConfigJson());
        assertEquals("new-plain", root.path("password").asText());
        assertEquals("old-sasl", root.path("saslPassword").asText());
        assertEquals("new-host", root.path("host").asText());
    }

    /**
     * 生成与后端解密配套的 RSA Base64 密文
     * <p>
     * {@code SecureUtils.encryptByRsaPublicKey} 将原始密文字节按 UTF-8 转字符串，与
     * {@code decryptByRsaPrivateKey} 的 Base64 解码不配套；这里按前端契约输出 Base64。
     * </p>
     *
     * @param plain 明文字符串
     * @return Base64 密文
     */
    private String encrypt(String plain) {
        return SecureUtil.rsa(null, RsaProperties.publicKey()).encryptBase64(plain,
            KeyType.PublicKey);
    }

    /**
     * 反射调用响应组装方法（protected，测试类不在同包）
     *
     * @param resp 响应对象
     * @throws Exception 反射调用异常
     */
    private void invokeFill(EtlDataSourceResp resp) throws Exception {
        Method fill = EtlDataSourceServiceImpl.class.getDeclaredMethod("fill", Object.class);
        fill.setAccessible(true);
        fill.invoke(service, resp);
    }

    /**
     * 构造合法的 JDBC 数据源请求
     *
     * @param password 密码（密文或空字符串）
     * @return 数据源请求参数
     */
    private EtlDataSourceReq jdbcReq(String password) {
        EtlDataSourceReq req = new EtlDataSourceReq();
        req.setName("test-ds");
        req.setCode("test_ds");
        req.setDbType(EtlDbTypeEnum.MYSQL);
        req.setHost("127.0.0.1");
        req.setPort(3306);
        req.setDatabaseName("demo");
        req.setJdbcUrl("jdbc:mysql://127.0.0.1:3306/demo");
        req.setUsername("root");
        req.setPassword(password);
        return req;
    }

    /**
     * 构造非 JDBC 数据源请求
     *
     * @param dbType        连接器类型
     * @param extConfigJson 扩展配置 JSON
     * @return 数据源请求参数
     */
    private EtlDataSourceReq nonJdbcReq(EtlDbTypeEnum dbType, String extConfigJson) {
        EtlDataSourceReq req = new EtlDataSourceReq();
        req.setName("test-ds");
        req.setCode("test_ds");
        req.setDbType(dbType);
        req.setExtConfigJson(extConfigJson);
        return req;
    }
}

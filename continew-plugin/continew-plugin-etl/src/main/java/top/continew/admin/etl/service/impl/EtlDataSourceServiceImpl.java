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

package top.continew.admin.etl.service.impl;

import cn.hutool.core.map.MapUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import top.continew.admin.common.base.service.BaseServiceImpl;
import top.continew.admin.common.util.SecureUtils;
import top.continew.admin.etl.config.EtlPluginProperties;
import top.continew.admin.etl.enums.EtlDbTypeEnum;
import top.continew.admin.etl.mapper.EtlDataSourceMapper;
import top.continew.admin.etl.mapper.EtlJobMapper;
import top.continew.admin.etl.mapper.EtlSqlHistoryMapper;
import top.continew.admin.etl.model.entity.EtlDataSourceDO;
import top.continew.admin.etl.model.entity.EtlJobDO;
import top.continew.admin.etl.model.entity.EtlSqlHistoryDO;
import top.continew.admin.etl.model.query.EtlDataSourceQuery;
import top.continew.admin.etl.model.req.EtlDataSourceReq;
import top.continew.admin.etl.model.resp.EtlDataSourceResp;
import top.continew.admin.etl.model.resp.SqlExecuteResult;
import top.continew.admin.etl.model.resp.SqlQueryResult;
import top.continew.admin.etl.service.EtlDataSourceService;
import top.continew.admin.etl.util.EtlConnectorUtils;
import top.continew.admin.etl.util.EtlSecretUtils;
import top.continew.starter.core.exception.BadRequestException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.SQLTimeoutException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * ETL 数据源业务实现
 *
 * @author wyf
 * @since 5.0.0
 */
@Service
@RequiredArgsConstructor
public class EtlDataSourceServiceImpl extends
    BaseServiceImpl<EtlDataSourceMapper, EtlDataSourceDO, EtlDataSourceResp, EtlDataSourceResp, EtlDataSourceQuery, EtlDataSourceReq>
    implements EtlDataSourceService {

    private final EtlSqlHistoryMapper sqlHistoryMapper;
    private final EtlJobMapper jobMapper;
    private final EtlPluginProperties pluginProperties;

    /**
     * 查询防护默认最大返回行数（配置缺失或非法时兜底）
     */
    private static final int DEFAULT_MAX_ROWS = 5000;

    /**
     * 查询防护默认超时秒数（配置缺失或非法时兜底）
     */
    private static final int DEFAULT_TIMEOUT_SECONDS = 30;

    /**
     * 单次脚本默认最大语句条数（配置缺失或非法时兜底）
     */
    private static final int DEFAULT_MAX_STATEMENTS = 100;

    /**
     * 默认允许执行的语句类型，DROP/TRUNCATE 需显式开启 allowDangerous 才放行
     */
    private static final Set<String> ALLOWED_SQL_TYPES = Set
        .of("INSERT", "UPDATE", "DELETE", "CREATE", "ALTER");

    /**
     * 数据源密码解密失败提示
     */
    private static final String PASSWORD_DECRYPT_FAILED_MSG = "数据源密码解密失败，请使用加密方式提交";

    /**
     * 扩展配置 JSON 解析与序列化
     */
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    /**
     * 主键约束名前缀与追加短哈希长度
     */
    private static final String PK_CONSTRAINT_PREFIX = "PK_";
    private static final int PK_HASH_LENGTH = 8;

    /**
     * 新增前置处理：解密 RSA 密码，按数据源类型校验必填项，并规整非 JDBC 类型的 JDBC 专属字段
     *
     * @param req 创建请求参数
     */
    @Override
    public void beforeCreate(EtlDataSourceReq req) {
        decryptPasswords(req);
        normalizeAndValidate(req);
    }

    /**
     * 修改前置处理：按数据源类型校验必填项，并规整非 JDBC 类型的 JDBC 专属字段
     *
     * @param req 修改请求参数
     * @param id  数据源 ID
     */
    @Override
    public void beforeUpdate(EtlDataSourceReq req, Long id) {
        normalizeAndValidate(req);
    }

    /**
     * 响应组装：对外返回前脱敏扩展配置中的密码键
     * <p>
     * 详情与列表响应会被 access-log 记录，{@code extConfigJson} 中的明文密码必须在 Resp 层替换为掩码；
     * 此处理只作用于响应对象，不修改实体，内部渲染 SeaTunnel 配置仍从 DO 读取明文。
     * </p>
     *
     * @param obj 待填充的响应对象
     */
    @Override
    protected void fill(Object obj) {
        super.fill(obj);
        if (obj instanceof EtlDataSourceResp resp) {
            resp.setExtConfigJson(maskExtConfigPasswords(resp.getExtConfigJson()));
        }
    }

    /**
     * 删除前置处理：校验数据源是否被任务引用
     * <p>
     * 数据源被 ETL 任务作为源或目标引用时禁止删除，避免任务发布/执行时连接信息丢失；
     * 提示中列出引用该数据源的任务名称，便于用户先解绑。
     * </p>
     *
     * @param ids 待删除的数据源 ID 列表
     */
    @Override
    public void beforeDelete(List<Long> ids) {
        for (Long id : ids) {
            List<EtlJobDO> jobs = jobMapper.selectList(new LambdaQueryWrapper<EtlJobDO>()
                .and(w -> w.eq(EtlJobDO::getSourceDatasourceId, id)
                    .or()
                    .eq(EtlJobDO::getSinkDatasourceId, id)));
            if (jobs == null || jobs.isEmpty()) {
                continue;
            }
            String names = jobs.stream()
                .map(EtlJobDO::getJobName)
                .filter(StrUtil::isNotBlank)
                .limit(5)
                // 收集为可变列表，便于后续追加省略提示
                .collect(java.util.stream.Collectors.toCollection(ArrayList::new))
                .toString();
            EtlDataSourceDO dataSource = baseMapper.selectById(id);
            String dsName = dataSource != null ? dataSource.getName() : String.valueOf(id);
            throw new BadRequestException("数据源 [" + dsName + "] 已被 " + jobs.size() + " 个任务引用，无法删除："
                + names + "，请先修改或删除相关任务");
        }
    }

    /**
     * 校验并规整数据源请求参数
     * <p>
     * <ul>
     * <li>JDBC 类型：host/port/databaseName/jdbcUrl/username 必填</li>
     * <li>非 JDBC 类型：校验扩展配置 JSON 可解析，并将 JDBC 专属字段规整为空值，
     * 以满足数据库表的 NOT NULL 约束（host/port/databaseName/jdbcUrl 等）</li>
     * </ul>
     * </p>
     *
     * @param req 数据源请求参数
     */
    private void normalizeAndValidate(EtlDataSourceReq req) {
        EtlDbTypeEnum dbType = req.getDbType();
        if (dbType == null) {
            throw new BadRequestException("数据库类型不能为空");
        }
        if (dbType.isJdbc()) {
            if (StrUtil.isBlank(req.getHost())) {
                throw new BadRequestException("主机不能为空");
            }
            if (req.getPort() == null) {
                throw new BadRequestException("端口不能为空");
            }
            if (StrUtil.isBlank(req.getDatabaseName())) {
                throw new BadRequestException("数据库名不能为空");
            }
            if (StrUtil.isBlank(req.getJdbcUrl())) {
                throw new BadRequestException("JDBC URL 不能为空");
            }
            if (StrUtil.isBlank(req.getUsername())) {
                throw new BadRequestException("用户名不能为空");
            }
            return;
        }
        // 非 JDBC 连接器：连接信息存放在 extConfigJson，JDBC 专属字段留空
        if (StrUtil.isNotBlank(req.getExtConfigJson())
            && !req.getExtConfigJson().trim().startsWith("{")) {
            throw new BadRequestException("扩展配置必须为 JSON 对象格式，例如 {\"brokers\":\"127.0.0.1:9092\"}");
        }
        req.setHost("");
        req.setPort(0);
        req.setDatabaseName("");
        req.setSchemaName(null);
        req.setJdbcUrl("");
        if (req.getUsername() == null) {
            req.setUsername("");
        }
        if (req.getPassword() == null) {
            req.setPassword("");
        }
        req.setDriverClassName(null);
    }

    /**
     * 复制数据源
     * <p>
     * 复制除名称、编码外的全部配置，新数据源编码追加 _copy 后缀，状态默认启用。
     * </p>
     *
     * @param id 源数据源 ID
     * @return 新数据源 ID
     */
    @Override
    public Long copy(Long id) {
        EtlDataSourceDO source = getDataSourceOrThrow(id);
        EtlDataSourceDO copy = cn.hutool.core.bean.BeanUtil.toBean(source, EtlDataSourceDO.class);
        copy.setId(null);
        copy.setName(source.getName() + "_copy");
        copy.setCode(source.getCode() + "_copy");
        copy.setCreateUser(null);
        copy.setCreateTime(null);
        copy.setUpdateUser(null);
        copy.setUpdateTime(null);
        baseMapper.insert(copy);
        return copy.getId();
    }

    /**
     * 重写更新：先解密 RSA 密码，密码为空时保留原密码，避免编辑其他字段时密码被清空
     */
    @Override
    public void update(EtlDataSourceReq req, Long id) {
        EtlDataSourceDO oldEntity = baseMapper.selectById(id);
        if (oldEntity == null) {
            throw new BadRequestException("数据源不存在");
        }
        // 解密须在密码留空判断之前完成，确保密文不会因判空逻辑被直接落库
        decryptPassword(req);
        mergeExtConfigPasswords(req, oldEntity);
        // 密码留空表示不修改，用原密码填充
        if (StrUtil.isBlank(req.getPassword())) {
            req.setPassword(oldEntity.getPassword());
        }
        super.update(req, id);
    }

    /**
     * 解密请求中的全部密码
     * <p>
     * 明文密码出现在请求体即会被访问日志记录，故主密码字段与扩展配置中的密码键都只接受
     * RSA 密文；解密失败直接拒绝，不做「失败即当明文」的回退。
     * </p>
     *
     * @param req 数据源请求参数
     */
    private void decryptPasswords(EtlDataSourceReq req) {
        decryptPassword(req);
        decryptExtConfigPasswords(req);
    }

    /**
     * 解密主密码字段
     * <p>
     * 解密结果仅就地回填明文，由 {@code @FieldEncrypt} 负责落库加密。
     * </p>
     *
     * @param req 数据源请求参数
     */
    private void decryptPassword(EtlDataSourceReq req) {
        String encryptedPassword = req.getPassword();
        if (StrUtil.isBlank(encryptedPassword)) {
            return;
        }
        req.setPassword(SecureUtils.decryptPasswordByRsaPrivateKey(encryptedPassword,
            PASSWORD_DECRYPT_FAILED_MSG));
    }

    /**
     * 解密扩展配置 JSON 中的密码键
     * <p>
     * 非 JDBC 连接器（Elasticsearch、RabbitMQ 等）的密码位于 {@code extConfigJson}，
     * 嵌套对象与数组内符合 {@link EtlSecretUtils#isSecretKey(String)} 规则的非空字符串值
     * 一律按 RSA 密文严格解密，其余键原样保留。JDBC 数据源该字段通常为空，直接跳过。
     * </p>
     *
     * @param req 数据源请求参数
     */
    private void decryptExtConfigPasswords(EtlDataSourceReq req) {
        String extConfigJson = req.getExtConfigJson();
        if (StrUtil.isBlank(extConfigJson)) {
            return;
        }
        ObjectNode root = parseExtConfigObject(extConfigJson);
        if (root == null) {
            return;
        }
        if (decryptExtConfigPasswords(root)) {
            req.setExtConfigJson(writeExtConfig(root));
        }
    }

    /**
     * 递归解密扩展配置对象中的全部密码值
     *
     * @param node 扩展配置节点
     * @return {@code true}：存在解密的密码值
     */
    private static boolean decryptExtConfigPasswords(JsonNode node) {
        boolean changed = false;
        if (node instanceof ObjectNode objectNode) {
            List<String> fieldNames = new ArrayList<>();
            objectNode.propertyNames().forEach(fieldNames::add);
            for (String fieldName : fieldNames) {
                JsonNode value = objectNode.get(fieldName);
                if (EtlSecretUtils.isSecretKey(fieldName) && value.isTextual() && StrUtil
                    .isNotBlank(value.asText())) {
                    objectNode.put(fieldName, decryptExtConfigPassword(fieldName, value.asText()));
                    changed = true;
                } else {
                    changed |= decryptExtConfigPasswords(value);
                }
            }
        } else if (node instanceof ArrayNode arrayNode) {
            for (JsonNode child : arrayNode) {
                changed |= decryptExtConfigPasswords(child);
            }
        }
        return changed;
    }

    /**
     * 更新扩展配置：按掩码语义合并旧密码，并解密本次提交的密码键
     * <p>
     * 新配置中的密码键缺失或值为掩码 {@code ******} 时沿用同路径旧记录的值（旧配置由数据库
     * 读出，已是明文）；提交了真实值则视为 RSA 密文严格解密。其余键按新配置覆盖。
     * </p>
     *
     * @param req       数据源请求参数
     * @param oldEntity 数据库中的原数据源
     */
    private void mergeExtConfigPasswords(EtlDataSourceReq req, EtlDataSourceDO oldEntity) {
        String extConfigJson = req.getExtConfigJson();
        if (StrUtil.isBlank(extConfigJson)) {
            return;
        }
        ObjectNode newRoot = parseExtConfigObject(extConfigJson);
        if (newRoot == null) {
            return;
        }
        ObjectNode oldRoot = readExtConfigObjectOrNull(oldEntity.getExtConfigJson());
        if (mergeExtConfigPasswords(newRoot, oldRoot)) {
            req.setExtConfigJson(writeExtConfig(newRoot));
        }
    }

    /**
     * 递归合并扩展配置中的密码值，新旧节点按同路径对齐
     * <p>
     * 对象按键名对齐、数组按下标对齐，避免不同层级的同名密码键互相串值；未发生密码变更时
     * 调用方保留原始 JSON，不改动非密码值。
     * </p>
     *
     * @param newNode 新扩展配置节点
     * @param oldNode 同路径的旧扩展配置节点（可为空）
     * @return {@code true}：存在密码值变更
     */
    private static boolean mergeExtConfigPasswords(JsonNode newNode, JsonNode oldNode) {
        if (newNode instanceof ObjectNode newObject) {
            boolean changed = false;
            List<String> fieldNames = new ArrayList<>();
            newObject.propertyNames().forEach(fieldNames::add);
            for (String fieldName : fieldNames) {
                JsonNode value = newObject.get(fieldName);
                JsonNode oldValue = oldNode instanceof ObjectNode oldObject
                    ? oldObject.get(fieldName)
                    : null;
                if (EtlSecretUtils.isSecretKey(fieldName)) {
                    changed |= mergeExtConfigPassword(newObject, fieldName, value, oldValue);
                } else {
                    changed |= mergeExtConfigPasswords(value, oldValue);
                }
            }
            return restoreMissingExtConfigPasswords(newObject, oldNode, fieldNames) || changed;
        }
        if (newNode instanceof ArrayNode newArray) {
            boolean changed = false;
            ArrayNode oldArray = oldNode instanceof ArrayNode ? (ArrayNode) oldNode : null;
            for (int i = 0; i < newArray.size(); i++) {
                JsonNode oldValue =
                    oldArray != null && i < oldArray.size() ? oldArray.get(i) : null;
                changed |= mergeExtConfigPasswords(newArray.get(i), oldValue);
            }
            return changed;
        }
        return false;
    }

    /**
     * 补回新配置未提交的旧密码键
     * <p>
     * 只在同路径的同级对象内补回，不重建已被移除的嵌套结构，避免前端删除配置后又被旧值还原。
     * </p>
     *
     * @param newObject     新扩展配置对象
     * @param oldNode       同路径的旧扩展配置节点（可为空）
     * @param newFieldNames 新配置已提交的字段名
     * @return {@code true}：存在补回的密码值
     */
    private static boolean restoreMissingExtConfigPasswords(ObjectNode newObject,
        JsonNode oldNode,
        List<String> newFieldNames) {
        if (!(oldNode instanceof ObjectNode oldObject)) {
            return false;
        }
        boolean changed = false;
        List<String> oldFieldNames = new ArrayList<>();
        oldObject.propertyNames().forEach(oldFieldNames::add);
        for (String fieldName : oldFieldNames) {
            if (newFieldNames.contains(fieldName) || !EtlSecretUtils.isSecretKey(fieldName)) {
                continue;
            }
            JsonNode oldValue = oldObject.get(fieldName);
            if (oldValue.isTextual()) {
                newObject.put(fieldName, oldValue.asText());
                changed = true;
            }
        }
        return changed;
    }

    /**
     * 合并单个扩展配置密码值：掩码或空值沿用同路径旧值，真实密文严格解密
     *
     * @param parent    待写入的父对象
     * @param fieldName 密码键名
     * @param value     新密码值
     * @param oldValue  同路径的旧密码值（可为空）
     * @return {@code true}：密码值发生变更
     */
    private static boolean mergeExtConfigPassword(ObjectNode parent,
        String fieldName,
        JsonNode value,
        JsonNode oldValue) {
        if (value == null || value.isNull() || isReusablePasswordValue(value)) {
            if (oldValue != null && oldValue.isTextual()) {
                parent.put(fieldName, oldValue.asText());
                return true;
            }
            if (value != null && value.isTextual() && EtlSecretUtils.MASK.equals(value.asText())) {
                throw new BadRequestException("扩展配置字段 [" + fieldName
                    + "] 无历史密码可沿用，请提交加密密码");
            }
            return false;
        }
        if (!value.isTextual()) {
            throw new BadRequestException("扩展配置字段 [" + fieldName + "] 密码格式不正确");
        }
        parent.put(fieldName, decryptExtConfigPassword(fieldName, value.asText()));
        return true;
    }

    /**
     * 响应脱敏：将扩展配置中的非空密码值替换为掩码
     * <p>
     * 只作用于响应对象，解析失败或非对象 JSON 时原样返回，避免历史脏数据阻断列表查询。
     * </p>
     *
     * @param extConfigJson 扩展配置 JSON
     * @return 脱敏后的扩展配置 JSON
     */
    private String maskExtConfigPasswords(String extConfigJson) {
        ObjectNode root = readExtConfigObjectOrNull(extConfigJson);
        if (root == null) {
            return extConfigJson;
        }
        return maskExtConfigPasswords(root, extConfigJson);
    }

    /**
     * 递归脱敏扩展配置中的非空密码值
     *
     * @param node            扩展配置节点
     * @param maskedContainer 记录是否发生脱敏的容器
     */
    private static void maskExtConfigPasswords(JsonNode node, boolean[] maskedContainer) {
        if (node instanceof ObjectNode objectNode) {
            List<String> fieldNames = new ArrayList<>();
            objectNode.propertyNames().forEach(fieldNames::add);
            for (String fieldName : fieldNames) {
                JsonNode value = objectNode.get(fieldName);
                if (EtlSecretUtils.isSecretKey(fieldName) && value.isTextual() && !value.asText()
                    .isEmpty()) {
                    objectNode.put(fieldName, EtlSecretUtils.MASK);
                    maskedContainer[0] = true;
                } else {
                    maskExtConfigPasswords(value, maskedContainer);
                }
            }
        } else if (node instanceof ArrayNode arrayNode) {
            arrayNode.forEach(child -> maskExtConfigPasswords(child, maskedContainer));
        }
    }

    /**
     * 脱敏扩展配置对象并保持原 JSON 结构
     *
     * @param root         扩展配置根节点
     * @param originalJson 原始 JSON，用于无变更或序列化失败时回退
     * @return 脱敏后的扩展配置 JSON
     */
    private static String maskExtConfigPasswords(ObjectNode root, String originalJson) {
        boolean[] maskedContainer = new boolean[1];
        maskExtConfigPasswords(root, maskedContainer);
        if (!maskedContainer[0]) {
            return originalJson;
        }
        try {
            return OBJECT_MAPPER.writeValueAsString(root);
        } catch (JacksonException e) {
            // 读侧序列化失败不阻断响应，保留原值由后续治理处理
            return originalJson;
        }
    }

    /**
     * 判断扩展配置密码值是否应沿用旧值（掩码或空值）
     *
     * @param value 字段值
     * @return {@code true}：掩码或空字符串
     */
    private static boolean isReusablePasswordValue(JsonNode value) {
        return value.isTextual() && (EtlSecretUtils.MASK.equals(value.asText()) || StrUtil
            .isBlank(value.asText()));
    }

    /**
     * 解密单个扩展配置密码值
     *
     * @param fieldName         字段名
     * @param encryptedPassword 密码密文
     * @return 解密后的明文
     */
    private static String decryptExtConfigPassword(String fieldName, String encryptedPassword) {
        return SecureUtils.decryptPasswordByRsaPrivateKey(encryptedPassword,
            "扩展配置字段 [" + fieldName + "] 密码解密失败，请使用加密方式提交");
    }

    /**
     * 解析扩展配置 JSON 对象
     *
     * @param extConfigJson 扩展配置 JSON
     * @return JSON 对象根节点；入参为空或非对象时返回 null
     * @throws BadRequestException JSON 格式非法时抛出
     */
    private ObjectNode parseExtConfigObject(String extConfigJson) {
        JsonNode root;
        try {
            root = OBJECT_MAPPER.readTree(extConfigJson);
        } catch (JacksonException e) {
            throw new BadRequestException("扩展配置 JSON 解析失败，请检查格式");
        }
        return root != null && root.isObject() ? (ObjectNode) root : null;
    }

    /**
     * 宽松解析扩展配置 JSON 对象（用于读侧与旧数据）
     *
     * @param extConfigJson 扩展配置 JSON
     * @return JSON 对象根节点；入参为空、格式非法或非对象时返回 null
     */
    private ObjectNode readExtConfigObjectOrNull(String extConfigJson) {
        if (StrUtil.isBlank(extConfigJson)) {
            return null;
        }
        try {
            JsonNode root = OBJECT_MAPPER.readTree(extConfigJson);
            return root != null && root.isObject() ? (ObjectNode) root : null;
        } catch (JacksonException e) {
            return null;
        }
    }

    /**
     * 序列化扩展配置 JSON 对象
     *
     * @param root 扩展配置根节点
     * @return 序列化后的 JSON
     * @throws BadRequestException 序列化失败时抛出
     */
    private String writeExtConfig(ObjectNode root) {
        try {
            return OBJECT_MAPPER.writeValueAsString(root);
        } catch (JacksonException e) {
            throw new BadRequestException("扩展配置序列化失败");
        }
    }

    /**
     * 校验非 JDBC 数据源的扩展配置完整性
     * <p>
     * 非 JDBC 连接器（Kafka/Elasticsearch/Http/File/RabbitMQ）无法通过 JDBC 建立连接，
     * 此处按类型校验 extConfigJson 中的必填连接项，避免任务发布后才发现配置缺失。
     * </p>
     *
     * @param dataSource 数据源实体
     * @return 校验结果（success + message）
     */
    private Map<String, Object> testNonJdbcConfig(EtlDataSourceDO dataSource) {
        Map<String, Object> ext = EtlConnectorUtils.parseExtConfig(dataSource.getExtConfigJson());
        String missing = switch (dataSource.getDbType()) {
            case KAFKA -> EtlConnectorUtils.extValue(ext, "brokers", "bootstrapServers") == null
                ? "brokers（Kafka 集群地址）"
                : null;
            case ELASTICSEARCH -> EtlConnectorUtils.extValue(ext, "hosts", "host") == null
                ? "hosts（ES 地址）"
                : null;
            case HTTP -> EtlConnectorUtils.extValue(ext, "url") == null ? "url（请求地址）" : null;
            case FILE -> EtlConnectorUtils.extValue(ext, "path") == null ? "path（文件路径）" : null;
            case RABBITMQ -> {
                if (EtlConnectorUtils.extValue(ext, "host") == null) {
                    yield "host（RabbitMQ 主机）";
                }
                if (EtlConnectorUtils.extValue(ext, "queue") == null) {
                    yield "queue（队列名）";
                }
                yield null;
            }
            default -> null;
        };
        if (missing != null) {
            return MapUtil.builder("success", (Object) false)
                .put("message", "扩展配置缺少必填项：" + missing)
                .put("dbType", dataSource.getDbType())
                .map();
        }
        return MapUtil.builder("success", (Object) true)
            .put("message", "扩展配置校验通过（非 JDBC 数据源不做真实网络探测）")
            .put("dbType", dataSource.getDbType())
            .map();
    }

    /**
     * 断言数据源为 JDBC 类型
     * <p>
     * 表结构、字段、主键、SQL 执行、DDL 生成均为 JDBC 专属能力，非 JDBC 连接器调用时
     * 直接给出明确提示，避免空 JDBC URL 导致难以理解的底层异常。
     * </p>
     *
     * @param dataSource 数据源实体
     * @param capability 正在调用的能力名称（用于提示文案）
     */
    private void assertJdbcDataSource(EtlDataSourceDO dataSource, String capability) {
        if (dataSource.getDbType() == null || !dataSource.getDbType().isJdbc()) {
            String typeDesc = dataSource.getDbType() == null
                ? "未知"
                : dataSource.getDbType().getDescription();
            throw new BadRequestException("数据源 [" + dataSource
                .getName() + "] 为非 JDBC 连接器（" + typeDesc + "），不支持" + capability);
        }
    }

    @Override
    public Map<String, Object> testConnection(Long id) {
        EtlDataSourceDO dataSource = getDataSourceOrThrow(id);
        // 非 JDBC 连接器（Kafka/File/Http/Elasticsearch/RabbitMQ）：无 JDBC 连接可测，
        // 改为校验扩展配置（extConfigJson）中的必填连接项是否完整
        if (dataSource.getDbType() != null && !dataSource.getDbType().isJdbc()) {
            return testNonJdbcConfig(dataSource);
        }
        try (Connection conn = getDataSourceConnection(dataSource)) {
            return MapUtil.builder("success", (Object) true)
                .put("message", "连接测试成功")
                .put("dbType", dataSource.getDbType())
                .put("databaseProductName", conn.getMetaData().getDatabaseProductName())
                .put("databaseProductVersion", conn.getMetaData().getDatabaseProductVersion())
                .map();
        } catch (SQLException e) {
            // Oracle 连接标识不匹配（ORA-12505：SID 未注册 / ORA-12514：服务名未识别）时，
            // 自动在 SID 与服务名两种 URL 格式间互转并重试一次，成功则提示用户更新 JDBC URL
            if (EtlDbTypeEnum.ORACLE == dataSource.getDbType()
                && (e.getErrorCode() == 12505 || e.getErrorCode() == 12514)) {
                String alternateUrl = toAlternateOracleUrl(dataSource.getJdbcUrl());
                if (alternateUrl != null) {
                    try (Connection conn = DriverManager.getConnection(alternateUrl, dataSource
                        .getUsername(), dataSource.getPassword())) {
                        String mode = alternateUrl.contains("@//") ? "服务名" : "SID";
                        return MapUtil.builder("success", (Object) true)
                            .put("message", "连接测试成功（已自动改用" + mode
                                + "方式连接，请将数据源 JDBC URL 更新为：" + alternateUrl + "）")
                            .put("dbType", dataSource.getDbType())
                            .put("databaseProductName", conn.getMetaData().getDatabaseProductName())
                            .put("databaseProductVersion", conn.getMetaData()
                                .getDatabaseProductVersion())
                            .map();
                    } catch (SQLException ignored) {
                        // 互转重试仍失败，按原始异常返回失败结果
                    }
                }
            }
            return MapUtil.builder("success", (Object) false)
                .put("message", "连接测试失败：" + e.getMessage())
                .put("errorCode", e.getErrorCode())
                .map();
        }
    }

    @Override
    public void updateStatus(Long id, Integer status) {
        EtlDataSourceDO dataSource = getDataSourceOrThrow(id);
        dataSource.setStatus(cn.hutool.core.util.ObjUtil.equal(status, 1)
            ? top.continew.admin.common.enums.DisEnableStatusEnum.ENABLE
            : top.continew.admin.common.enums.DisEnableStatusEnum.DISABLE);
        baseMapper.updateById(dataSource);
    }

    @Override
    public List<String> listTables(Long id) {
        EtlDataSourceDO dataSource = getDataSourceOrThrow(id);
        assertJdbcDataSource(dataSource, "表列表查询");
        try (Connection conn = getDataSourceConnection(dataSource)) {
            List<String> tables = new ArrayList<>();
            // 按数据库类型规整 catalog/schema：MySQL 用 catalog（即 database name），Oracle/PG 系用 schema
            String catalog = resolveCatalog(conn, dataSource);
            String schema = resolveSchema(conn, dataSource);
            try (var rs = conn.getMetaData().getTables(catalog, schema, "%",
                new String[] {"TABLE", "VIEW"})) {
                while (rs.next()) {
                    String tableName = rs.getString("TABLE_NAME");
                    // 过滤掉系统表（以 SYS_、mysql、information_schema 等开头的）
                    if (!isSystemTable(tableName, dataSource.getDbType().getValue())) {
                        tables.add(tableName);
                    }
                }
            }
            return tables;
        } catch (SQLException e) {
            throw new BadRequestException("查询表列表失败：" + e.getMessage());
        }
    }

    /**
     * 判断是否为系统表，需过滤掉
     *
     * @param tableName 表名
     * @param dbType    数据库类型
     * @return 是否为系统表
     */
    private boolean isSystemTable(String tableName, String dbType) {
        if (tableName == null) {
            return false;
        }
        String upper = tableName.toUpperCase();
        // 通用系统表前缀
        if (upper.startsWith("SYS_") || upper.startsWith("BIN$")) {
            return true;
        }
        switch (dbType) {
            case "mysql":
                return upper.startsWith("MYSQL") || upper.startsWith("INFORMATION_SCHEMA") || upper
                    .startsWith("PERFORMANCE_SCHEMA") || upper.startsWith("SYS");
            case "postgresql":
            case "opengauss":
            case "kingbase":
                return upper.startsWith("PG_") || upper.startsWith("INFORMATION_SCHEMA") || upper
                    .startsWith("PGLOGICAL") || upper.startsWith("SQL_");
            case "oracle":
            case "dameng":
                // Oracle / 达梦：过滤数据字典视图和系统对象
                return upper.startsWith("ALL_") || upper.startsWith("USER_")
                    || upper.startsWith("DBA_") || upper
                        .startsWith("MDSYS")
                    || upper.startsWith("CTXSYS") || upper.startsWith("DBMS") || upper
                        .startsWith("XDB")
                    || upper.startsWith("WMSYS") || upper.startsWith("EXFSYS") || upper
                        .startsWith("ORDDATA")
                    || upper.startsWith("ORDSYS") || upper.startsWith("SYS") || upper
                        .startsWith("CTISYS")
                    || upper.startsWith("V$") || upper.startsWith("GV$") || upper
                        .startsWith("VSY")
                    || upper.startsWith("MTAB$") || upper.startsWith("##");
            case "sqlserver":
                return upper.startsWith("SYS");
            default:
                return false;
        }
    }

    @Override
    public List<Map<String, Object>> listColumns(Long id, String tableName) {
        EtlDataSourceDO dataSource = getDataSourceOrThrow(id);
        assertJdbcDataSource(dataSource, "表字段查询");
        try (Connection conn = getDataSourceConnection(dataSource)) {
            List<Map<String, Object>> columns = new ArrayList<>();
            String catalog = resolveCatalog(conn, dataSource);
            String schema = resolveSchema(conn, dataSource);
            try (var rs =
                conn.getMetaData().getColumns(catalog, schema, tableName, "%")) {
                while (rs.next()) {
                    Map<String, Object> col = new LinkedHashMap<>();
                    col.put("columnName", rs.getString("COLUMN_NAME"));
                    col.put("dataType", rs.getInt("DATA_TYPE"));
                    col.put("typeName", rs.getString("TYPE_NAME"));
                    col.put("columnSize", rs.getInt("COLUMN_SIZE"));
                    col.put("nullable", rs.getInt("NULLABLE") == 1);
                    col.put("remarks", rs.getString("REMARKS"));
                    columns.add(col);
                }
            }
            return columns;
        } catch (SQLException e) {
            throw new BadRequestException("查询表字段失败：" + e.getMessage());
        }
    }

    @Override
    public List<String> listPrimaryKeys(Long id, String tableName) {
        EtlDataSourceDO dataSource = getDataSourceOrThrow(id);
        assertJdbcDataSource(dataSource, "表主键查询");
        try (Connection conn = getDataSourceConnection(dataSource)) {
            List<String> primaryKeys = new ArrayList<>();
            // 按数据库类型规整 catalog/schema，与 listTables/listColumns 保持一致
            String catalog = resolveCatalog(conn, dataSource);
            String schema = resolveSchema(conn, dataSource);
            try (var rs = conn.getMetaData().getPrimaryKeys(catalog, schema, tableName)) {
                while (rs.next()) {
                    String columnName = rs.getString("COLUMN_NAME");
                    if (columnName != null && !columnName.isBlank()) {
                        primaryKeys.add(columnName);
                    }
                }
            }
            return primaryKeys;
        } catch (SQLException e) {
            throw new BadRequestException("查询表主键失败：" + e.getMessage());
        }
    }

    @Override
    public List<String> listSqlColumns(Long id, String sql) {
        EtlDataSourceDO dataSource = getDataSourceOrThrow(id);
        assertJdbcDataSource(dataSource, "SQL 列名解析");
        // 该接口仅要求列表权限，必须限制为单条只读语句，避免借助列名解析执行任意 SQL
        String singleSql = requireSingleStatement(sql, "SQL 列名解析");
        String sqlType = detectSqlType(singleSql);
        if (!"SELECT".equals(sqlType) && !"EXPLAIN".equals(sqlType)) {
            throw new BadRequestException("SQL 列名解析仅支持 SELECT/EXPLAIN 语句，当前语句类型：" + sqlType);
        }
        try (Connection conn = getDataSourceConnection(dataSource);
            PreparedStatement stmt = conn.prepareStatement(singleSql)) {
            List<String> columns = new ArrayList<>();
            // 仅读取预编译元数据，不执行语句（跨库兼容，避免大表 OOM 与越权执行）
            ResultSetMetaData metaData = stmt.getMetaData();
            // 驱动未在预编译阶段返回元数据时直接返回空列表，禁止退化为 execute()
            if (metaData != null) {
                for (int i = 1; i <= metaData.getColumnCount(); i++) {
                    columns.add(metaData.getColumnLabel(i));
                }
            }
            return columns;
        } catch (SQLException e) {
            throw new BadRequestException("解析 SQL 列名失败：" + e.getMessage());
        }
    }

    /**
     * 拆分 SQL 脚本并要求其中仅含一条语句
     *
     * @param sql        SQL 脚本
     * @param capability 正在调用的能力名称（用于提示文案）
     * @return 单条语句（已去除首尾空白与末尾分号）
     */
    private String requireSingleStatement(String sql, String capability) {
        List<String> statements = splitSqlStatements(sql);
        if (statements.isEmpty()) {
            throw new BadRequestException("SQL 不能为空");
        }
        if (statements.size() > 1) {
            throw new BadRequestException(capability + "仅支持单条语句，当前提交 " + statements
                .size() + " 条");
        }
        return statements.get(0);
    }

    /**
     * 根据数据源 ID 查询数据源实体，不存在时抛出异常
     *
     * @param id 数据源 ID
     * @return 数据源实体
     */
    private EtlDataSourceDO getDataSourceOrThrow(Long id) {
        EtlDataSourceDO dataSource = baseMapper.selectById(id);
        if (dataSource == null) {
            throw new BadRequestException("数据源不存在");
        }
        return dataSource;
    }

    /**
     * 根据数据源配置创建 JDBC 连接
     *
     * @param dataSource 数据源实体
     * @return JDBC 连接
     * @throws SQLException 连接异常
     */
    private Connection getDataSourceConnection(EtlDataSourceDO dataSource) throws SQLException {
        return DriverManager.getConnection(dataSource.getJdbcUrl(), dataSource.getUsername(),
            dataSource.getPassword());
    }

    /**
     * 将 Oracle JDBC URL 在 SID 与服务名两种格式间互转
     *
     * <p>转换规则：
     * <ul>
     * <li>SID 格式 {@code jdbc:oracle:thin:@host:port:sid} → 服务名格式
     * {@code jdbc:oracle:thin:@//host:port/service}</li>
     * <li>服务名格式 {@code jdbc:oracle:thin:@//host:port/service} → SID 格式
     * {@code jdbc:oracle:thin:@host:port:sid}</li>
     * <li>其他格式（如 DESCRIPTION 长格式）不支持转换，返回 null</li>
     * </ul>
     *
     * @param jdbcUrl 原始 JDBC URL
     * @return 互转后的 URL，无法识别时返回 null
     */
    private String toAlternateOracleUrl(String jdbcUrl) {
        int atIdx = jdbcUrl.lastIndexOf('@');
        if (atIdx < 0) {
            return null;
        }
        String prefix = jdbcUrl.substring(0, atIdx + 1);
        String target = jdbcUrl.substring(atIdx + 1);
        // 服务名格式（@//host:port/service）→ SID 格式（@host:port:sid）
        if (target.startsWith("//")) {
            String rest = target.substring(2);
            int slashIdx = rest.indexOf('/');
            if (slashIdx < 0) {
                return null;
            }
            String[] hostPort = rest.substring(0, slashIdx).split(":");
            String service = rest.substring(slashIdx + 1);
            if (hostPort.length != 2 || StrUtil.hasBlank(hostPort) || StrUtil.isBlank(service)) {
                return null;
            }
            return prefix + hostPort[0] + ":" + hostPort[1] + ":" + service;
        }
        // SID 格式（@host:port:sid）→ 服务名格式（@//host:port/service）
        String[] parts = target.split(":");
        if (parts.length != 3 || StrUtil.hasBlank(parts)) {
            return null;
        }
        return prefix + "//" + parts[0] + ":" + parts[1] + "/" + parts[2];
    }

    /**
     * 按数据库类型规整 JDBC 元数据查询使用的 catalog
     *
     * <p>MySQL/SQLServer 使用 catalog 承载数据库名（优先取配置的 databaseName）；
     * Oracle/达梦不支持 catalog，固定返回 null；其余数据库返回当前连接的 catalog。</p>
     *
     * @param conn       数据库连接
     * @param dataSource 数据源实体
     * @return 规整后的 catalog，无则为 null
     * @throws SQLException 获取连接 catalog 失败时抛出
     */
    private String resolveCatalog(Connection conn, EtlDataSourceDO dataSource) throws SQLException {
        return switch (dataSource.getDbType()) {
            case ORACLE, DAMENG -> null;
            case MYSQL, SQLSERVER -> StrUtil.isNotBlank(dataSource.getDatabaseName())
                ? dataSource.getDatabaseName() : conn.getCatalog();
            default -> conn.getCatalog();
        };
    }

    /**
     * 按数据库类型规整 JDBC 元数据查询使用的 schema
     *
     * <p>规整规则：
     * <ul>
     * <li>Oracle/达梦：元数据中 schema 统一存储为大写，未加引号的配置值需转大写，
     * 否则 getTables/getColumns 匹配不到任何对象（表列表为空的根因）；
     * 未配置时回退当前连接用户（大写）</li>
     * <li>PostgreSQL/金仓/高斯：未配置时回退默认 schema "public"</li>
     * <li>SQLServer：未配置时回退默认 schema "dbo"</li>
     * <li>MySQL：无 schema 概念，返回 null</li>
     * </ul>
     *
     * @param conn       数据库连接
     * @param dataSource 数据源实体
     * @return 规整后的 schema，无则为 null
     */
    private String resolveSchema(Connection conn, EtlDataSourceDO dataSource) {
        String schemaName = stripQuotes(dataSource.getSchemaName());
        return switch (dataSource.getDbType()) {
            case ORACLE, DAMENG -> {
                String schema = schemaName != null ? schemaName.toUpperCase() : null;
                yield StrUtil.isNotBlank(schema) ? schema : getDefaultSchema(conn, dataSource);
            }
            case MYSQL -> null;
            case POSTGRESQL, KINGBASE, OPENGAUSS -> StrUtil.isNotBlank(schemaName)
                ? schemaName : "public";
            case SQLSERVER -> StrUtil.isNotBlank(schemaName) ? schemaName : "dbo";
            // 非 JDBC 连接器类型无 schema 概念
            default -> null;
        };
    }

    /**
     * 获取 Oracle/达梦未配置 schema 时的默认 schema（当前连接用户，大写）
     *
     * @param conn       数据库连接
     * @param dataSource 数据源实体
     * @return 默认 schema，无法获取时返回 null（表示查询当前用户全部可见对象）
     */
    private String getDefaultSchema(Connection conn, EtlDataSourceDO dataSource) {
        try {
            String schema = conn.getSchema();
            if (StrUtil.isNotBlank(schema)) {
                return schema.toUpperCase();
            }
        } catch (SQLException e) {
            // 部分驱动未实现 getSchema，忽略后回退用户名
        }
        return dataSource.getUsername() != null ? dataSource.getUsername().toUpperCase() : null;
    }

    /**
     * 去除标识符首尾的双引号
     *
     * <p>用户以双引号包裹 schema 时表示显式指定大小写（如 "myuser"），
     * JDBC 元数据匹配需传入去引号后的原始值。</p>
     *
     * @param identifier 原始标识符
     * @return 去除首尾双引号并 trim 后的标识符，入参为 null 时返回 null
     */
    private String stripQuotes(String identifier) {
        if (identifier == null) {
            return null;
        }
        String trimmed = identifier.trim();
        if (trimmed.length() >= 2 && trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
            return trimmed.substring(1, trimmed.length() - 1);
        }
        return trimmed;
    }

    @Override
    public SqlQueryResult executeQuery(Long id, String sql) {
        EtlDataSourceDO dataSource = getDataSourceOrThrow(id);
        assertJdbcDataSource(dataSource, "SQL 查询");
        // 仅允许单条只读语句，避免通过查询接口执行 DML/DDL 或拼接多语句
        String singleSql = requireSingleStatement(sql, "查询接口");
        String sqlType = detectSqlType(singleSql);
        if (!"SELECT".equals(sqlType)) {
            throw new BadRequestException("查询接口仅支持 SELECT 语句，当前语句类型：" + sqlType);
        }
        int maxRows = resolveMaxRows();
        int timeoutSeconds = resolveTimeoutSeconds();
        long startTime = System.currentTimeMillis();
        try (Connection conn = getDataSourceConnection(dataSource);
            Statement stmt = conn.createStatement()) {
            // 多取一行用于判断结果是否被截断，配合 setMaxRows 避免大表全量装入内存
            stmt.setMaxRows(maxRows + 1);
            stmt.setQueryTimeout(timeoutSeconds);
            ResultSet rs = stmt.executeQuery(singleSql);
            ResultSetMetaData metaData = rs.getMetaData();
            int columnCount = metaData.getColumnCount();
            List<String> columns = new ArrayList<>();
            for (int i = 1; i <= columnCount; i++) {
                columns.add(metaData.getColumnLabel(i));
            }
            List<Map<String, Object>> rows = new ArrayList<>();
            while (rs.next()) {
                Map<String, Object> row = new LinkedHashMap<>();
                for (int i = 1; i <= columnCount; i++) {
                    row.put(columns.get(i - 1), rs.getObject(i));
                }
                rows.add(row);
            }
            boolean truncated = rows.size() > maxRows;
            if (truncated) {
                // 丢弃用于探测的第 maxRows+1 行，保证返回行数不超过上限
                rows.remove(rows.size() - 1);
            }
            SqlQueryResult result = new SqlQueryResult();
            result.setColumns(columns);
            result.setRows(rows);
            result.setAffectedRows(rows.size());
            result.setTruncated(truncated);
            if (truncated) {
                result.setMessage("结果已截断，仅返回前 " + maxRows + " 行，请通过 WHERE 条件缩小范围");
            }
            saveHistory(id, dataSource.getName(), sql, "SELECT", 1, rows.size(), null, System
                .currentTimeMillis() - startTime);
            return result;
        } catch (SQLTimeoutException e) {
            saveHistory(id, dataSource.getName(), sql, "SELECT", 2, 0, "查询超时", System
                .currentTimeMillis() - startTime);
            throw new BadRequestException("查询超时（超过 " + timeoutSeconds + " 秒），已终止执行");
        } catch (SQLException e) {
            saveHistory(id, dataSource.getName(), sql, "SELECT", 2, 0, e.getMessage(), System
                .currentTimeMillis() - startTime);
            throw new BadRequestException("SQL 执行失败：" + e.getMessage());
        }
    }

    /**
     * 解析查询最大返回行数配置
     *
     * @return 最大返回行数
     */
    private int resolveMaxRows() {
        EtlPluginProperties.Query query = pluginProperties.getQuery();
        return query != null && query.getMaxRows() != null && query.getMaxRows() > 0
            ? query.getMaxRows()
            : DEFAULT_MAX_ROWS;
    }

    /**
     * 解析查询超时秒数配置
     *
     * @return 超时秒数
     */
    private int resolveTimeoutSeconds() {
        EtlPluginProperties.Query query = pluginProperties.getQuery();
        return query != null && query.getTimeoutSeconds() != null && query.getTimeoutSeconds() > 0
            ? query.getTimeoutSeconds()
            : DEFAULT_TIMEOUT_SECONDS;
    }

    /**
     * 解析单次脚本最大语句条数配置
     *
     * @return 最大语句条数
     */
    private int resolveMaxStatements() {
        EtlPluginProperties.Execute execute = pluginProperties.getExecute();
        return execute != null && execute.getMaxStatements() != null
            && execute.getMaxStatements() > 0 ? execute.getMaxStatements() : DEFAULT_MAX_STATEMENTS;
    }

    @Override
    public SqlExecuteResult executeSql(Long id, String sql, boolean allowDangerous) {
        EtlDataSourceDO dataSource = getDataSourceOrThrow(id);
        assertJdbcDataSource(dataSource, "SQL 执行");
        // 按引号感知的方式拆分多条 SQL，避免字符串/注释内的分号被误拆
        List<String> statements = splitSqlStatements(sql);
        if (statements.isEmpty()) {
            throw new BadRequestException("SQL 不能为空");
        }
        int maxStatements = resolveMaxStatements();
        if (statements.size() > maxStatements) {
            throw new BadRequestException("单次最多执行 " + maxStatements + " 条 SQL，当前提交 " + statements
                .size() + " 条，请拆分后再执行");
        }
        // 执行前先整体校验语句类型，避免危险语句位于脚本后段时前半段已产生副作用
        List<String> sqlTypes = validateSqlTypes(statements, allowDangerous);
        long startTime = System.currentTimeMillis();
        // 与 executeQuery 一致，为批量执行的每条语句设置查询超时，避免失控 DDL/DML 长时间占用连接
        int timeoutSeconds = resolveTimeoutSeconds();
        int totalAffected = 0;
        int executed = 0;
        List<String> messages = new ArrayList<>();
        try (Connection conn = getDataSourceConnection(dataSource);
            Statement stmt = conn.createStatement()) {
            stmt.setQueryTimeout(timeoutSeconds);
            for (String singleSql : statements) {
                int affected = stmt.executeUpdate(singleSql);
                totalAffected += affected;
                messages.add(String.format("[%s] 影响 %d 行", sqlTypes.get(executed), affected));
                executed++;
            }
            SqlExecuteResult result = new SqlExecuteResult();
            result.setAffectedRows(totalAffected);
            result.setMessages(messages);
            saveHistory(id, dataSource.getName(), sql, detectSqlType(statements.get(0)), 1,
                totalAffected, null,
                System.currentTimeMillis() - startTime);
            return result;
        } catch (SQLException e) {
            // 无事务包裹，逐条自动提交；失败时明确告知已提交的条数，不假装原子
            String failure = executed > 0
                ? "第 " + (executed + 1) + " 条 SQL 执行失败（前 " + executed + " 条已提交）：" + e
                    .getMessage()
                : "第 1 条 SQL 执行失败：" + e.getMessage();
            saveHistory(id, dataSource.getName(), sql, detectSqlType(statements.get(0)), 2,
                totalAffected,
                e.getMessage(), System.currentTimeMillis() - startTime);
            throw new BadRequestException(failure);
        }
    }

    /**
     * 校验脚本中各语句类型
     * <p>
     * 默认允许 INSERT/UPDATE/DELETE/CREATE/ALTER；DROP/TRUNCATE 仅在显式开启 allowDangerous 时放行；
     * 其余类型（如 GRANT、CALL 等）一律拒绝。
     * </p>
     *
     * @param statements     待执行的语句列表
     * @param allowDangerous 是否允许危险语句
     * @return 与语句列表一一对应的语句类型
     */
    private List<String> validateSqlTypes(List<String> statements, boolean allowDangerous) {
        List<String> sqlTypes = new ArrayList<>(statements.size());
        for (int i = 0; i < statements.size(); i++) {
            String statement = statements.get(i);
            String sqlType = detectSqlType(statement);
            boolean dangerous = "DROP".equals(sqlType) || "TRUNCATE".equals(sqlType);
            if (ALLOWED_SQL_TYPES.contains(sqlType) || (dangerous && allowDangerous)) {
                sqlTypes.add(sqlType);
                continue;
            }
            if (dangerous) {
                throw new BadRequestException("第 " + (i + 1) + " 条为 " + sqlType
                    + " 语句，属于危险操作，确认执行请显式设置 allowDangerous=true");
            }
            throw new BadRequestException("第 " + (i + 1) + " 条语句类型不受支持：" + sqlType
                + "，仅允许 INSERT/UPDATE/DELETE/CREATE/ALTER（DROP/TRUNCATE 需 allowDangerous=true）");
        }
        return sqlTypes;
    }

    /**
     * 检测 SQL 类型
     *
     * @param sql SQL 语句
     * @return SQL 类型字符串
     */
    private String detectSqlType(String sql) {
        String upper = sql.trim().toUpperCase();
        if (upper.startsWith("SELECT")) {
            return "SELECT";
        }
        if (upper.startsWith("INSERT")) {
            return "INSERT";
        }
        if (upper.startsWith("UPDATE")) {
            return "UPDATE";
        }
        if (upper.startsWith("DELETE")) {
            return "DELETE";
        }
        if (upper.startsWith("CREATE")) {
            return "CREATE";
        }
        if (upper.startsWith("ALTER")) {
            return "ALTER";
        }
        if (upper.startsWith("DROP")) {
            return "DROP";
        }
        if (upper.startsWith("TRUNCATE")) {
            return "TRUNCATE";
        }
        if (upper.startsWith("EXPLAIN")) {
            return "EXPLAIN";
        }
        return "UNKNOWN";
    }

    /**
     * 保存 SQL 执行历史
     *
     * @param datasourceId   数据源 ID
     * @param datasourceName 数据源名称
     * @param sql            SQL 内容
     * @param sqlType        SQL 类型
     * @param status         执行状态（1：成功；2：失败）
     * @param affectedRows   影响行数
     * @param errorMessage   错误信息
     * @param costMs         执行耗时（毫秒）
     */
    private void saveHistory(Long datasourceId,
        String datasourceName,
        String sql,
        String sqlType,
        int status,
        int affectedRows,
        String errorMessage,
        long costMs) {
        EtlSqlHistoryDO history = new EtlSqlHistoryDO();
        history.setDatasourceId(datasourceId);
        history.setDatasourceName(datasourceName);
        history.setSqlContent(sql);
        history.setSqlType(sqlType);
        history.setStatus(status);
        history.setAffectedRows(affectedRows);
        history.setErrorMessage(errorMessage);
        history.setCostMs(costMs);
        sqlHistoryMapper.insert(history);
    }

    @Override
    public String generateDdl(Long id, String tableName) {
        return generateDdl(id, tableName, null);
    }

    @Override
    public String generateDdl(Long id, String tableName, String targetDbType) {
        EtlDataSourceDO dataSource = getDataSourceOrThrow(id);
        assertJdbcDataSource(dataSource, "DDL 生成");
        // 表名来源于路径参数，先做白名单校验，避免借表名拼出任意 DDL
        String safeTableName = validateTableName(tableName);
        // 确定目标数据库类型：优先用 targetDbType，否则用源数据源类型
        EtlDbTypeEnum effectiveDbType;
        if (StrUtil.isNotBlank(targetDbType)) {
            try {
                effectiveDbType = EtlDbTypeEnum.valueOf(targetDbType.trim().toUpperCase());
            } catch (IllegalArgumentException e) {
                throw new BadRequestException("不支持的目标数据库类型：" + targetDbType);
            }
        } else {
            effectiveDbType = dataSource.getDbType();
        }
        try (Connection conn = getDataSourceConnection(dataSource)) {
            DatabaseMetaData metaData = conn.getMetaData();
            String catalog = resolveCatalog(conn, dataSource);
            String schema = resolveSchema(conn, dataSource);

            // 查询字段信息（按列名去重，部分数据库驱动可能返回重复列）
            List<Map<String, Object>> columns = new ArrayList<>();
            Set<String> seenColumnNames = new HashSet<>();
            try (ResultSet rs = metaData.getColumns(catalog, schema, safeTableName, "%")) {
                while (rs.next()) {
                    String colName = rs.getString("COLUMN_NAME");
                    // 跳过重复列（部分数据库驱动在特定 schema 配置下会返回重复列）
                    if (colName != null && !seenColumnNames.add(colName.toUpperCase())) {
                        continue;
                    }
                    Map<String, Object> col = new LinkedHashMap<>();
                    col.put("columnName", colName);
                    col.put("dataType", rs.getInt("DATA_TYPE"));
                    col.put("typeName", rs.getString("TYPE_NAME"));
                    col.put("columnSize", rs.getInt("COLUMN_SIZE"));
                    col.put("decimalDigits", rs.getInt("DECIMAL_DIGITS"));
                    col.put("nullable", rs.getInt("NULLABLE") == 1);
                    col.put("remarks", rs.getString("REMARKS"));
                    col.put("defaultValue", rs.getString("COLUMN_DEF"));
                    col.put("autoIncrement",
                        "YES".equalsIgnoreCase(rs.getString("IS_AUTOINCREMENT")));
                    columns.add(col);
                }
            }
            if (columns.isEmpty()) {
                throw new BadRequestException("表不存在或无字段信息：" + safeTableName);
            }

            // 查询主键
            Set<String> primaryKeys = new LinkedHashSet<>();
            try (ResultSet rs = metaData.getPrimaryKeys(catalog, schema, safeTableName)) {
                while (rs.next()) {
                    primaryKeys.add(rs.getString("COLUMN_NAME"));
                }
            }

            // 根据数据库类型生成 DDL
            return buildDdl(safeTableName, columns, primaryKeys, effectiveDbType);
        } catch (SQLException e) {
            throw new BadRequestException("生成 DDL 失败：" + e.getMessage());
        }
    }

    /**
     * 根据数据库类型拼装 CREATE TABLE DDL 语句
     *
     * @param tableName   表名
     * @param columns     字段列表
     * @param primaryKeys 主键字段名集合
     * @param dbType      数据库类型
     * @return DDL 语句
     */
    @SuppressWarnings("unchecked")
    private String buildDdl(String tableName,
        List<Map<String, Object>> columns,
        Set<String> primaryKeys,
        EtlDbTypeEnum dbType) {
        StringBuilder sb = new StringBuilder();
        sb.append("CREATE TABLE ").append(quoteIdentifier(tableName, dbType)).append(" (\n");

        List<String> pkColumnNames = new ArrayList<>();
        for (int i = 0; i < columns.size(); i++) {
            Map<String, Object> col = columns.get(i);
            String colName = (String) col.get("columnName");
            String typeName = (String) col.get("typeName");
            int columnSize = (Integer) col.get("columnSize");
            int decimalDigits =
                col.get("decimalDigits") != null ? (Integer) col.get("decimalDigits") : 0;
            boolean nullable = (Boolean) col.get("nullable");
            String remarks = (String) col.get("remarks");
            String defaultValue = (String) col.get("defaultValue");
            boolean autoIncrement =
                col.get("autoIncrement") != null && (Boolean) col.get("autoIncrement");

            sb.append("  ").append(quoteIdentifier(colName, dbType)).append(" ");

            // 类型映射
            sb.append(mapColumnType(typeName, columnSize, decimalDigits, dbType));

            // 自增
            if (autoIncrement) {
                switch (dbType) {
                    case MYSQL -> sb.append(" AUTO_INCREMENT");
                    case SQLSERVER -> sb.append(" IDENTITY(1,1)");
                    default -> { /* Oracle/PG 用序列，此处略 */
                    }
                }
            }

            // 标准列定义顺序：列名 类型 DEFAULT 值 NOT NULL（DEFAULT 必须在 NOT NULL 之前）
            // 默认值
            if (StrUtil.isNotBlank(defaultValue)) {
                sb.append(" DEFAULT ").append(formatDefaultValue(defaultValue, typeName));
            }

            // 非空
            if (!nullable) {
                sb.append(" NOT NULL");
            }

            // MySQL 行内注释
            if (EtlDbTypeEnum.MYSQL == dbType && StrUtil.isNotBlank(remarks)) {
                sb.append(" COMMENT '").append(remarks.replace("'", "''")).append("'");
            }

            // 主键标记（SQLServer 风格用 PRIMARY KEY）
            if (primaryKeys.contains(colName) && EtlDbTypeEnum.SQLSERVER == dbType) {
                sb.append(" PRIMARY KEY");
            }

            if (i < columns.size() - 1
                || (!primaryKeys.isEmpty() && EtlDbTypeEnum.SQLSERVER != dbType)) {
                sb.append(",");
            }
            sb.append("\n");

            if (primaryKeys.contains(colName)) {
                pkColumnNames.add(colName);
            }
        }

        // 主键约束（非 SQLServer 行内模式），显式命名以便审计与后续维护
        if (!pkColumnNames.isEmpty() && EtlDbTypeEnum.SQLSERVER != dbType) {
            sb.append("  CONSTRAINT ")
                .append(buildPkConstraintName(tableName, dbType))
                .append(" PRIMARY KEY (");
            for (int i = 0; i < pkColumnNames.size(); i++) {
                if (i > 0) {
                    sb.append(", ");
                }
                sb.append(quoteIdentifier(pkColumnNames.get(i), dbType));
            }
            sb.append(")\n");
        }

        sb.append(")");

        // MySQL 表级注释和存储引擎
        if (EtlDbTypeEnum.MYSQL == dbType) {
            sb.append(" ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;");
        } else {
            sb.append(";");
        }

        // PostgreSQL/Oracle 字段注释单独语句
        if (EtlDbTypeEnum.POSTGRESQL == dbType || EtlDbTypeEnum.OPENGAUSS == dbType
            || EtlDbTypeEnum.KINGBASE == dbType || EtlDbTypeEnum.ORACLE == dbType
            || EtlDbTypeEnum.DAMENG == dbType) {
            for (Map<String, Object> col : columns) {
                String remarks = (String) col.get("remarks");
                if (StrUtil.isNotBlank(remarks)) {
                    String colName = (String) col.get("columnName");
                    sb.append("\nCOMMENT ON COLUMN ")
                        .append(quoteIdentifier(tableName, dbType))
                        .append(".")
                        .append(quoteIdentifier(colName, dbType))
                        .append(" IS '")
                        .append(remarks.replace("'", "''"))
                        .append("';");
                }
            }
        }

        return sb.toString();
    }

    /**
     * 生成表级主键约束名：PK_ + 表名，按目标库大小写与标识符规则清洗；
     * 清洗导致原名变化或超出标识符长度上限时，追加基于原表名计算的短哈希避免撞名
     *
     * @param tableName 表名
     * @param dbType    目标数据库类型
     * @return 主键约束名
     */
    private String buildPkConstraintName(String tableName, EtlDbTypeEnum dbType) {
        String baseTableName = StrUtil.isBlank(tableName) ? "TABLE" : tableName.trim();
        // 非标识符字符统一替换为下划线，避免约束名出现需引号包裹的字符
        String sanitizedTableName = baseTableName.replaceAll("[^A-Za-z0-9_$]", "_");
        String candidate = PK_CONSTRAINT_PREFIX + sanitizedTableName;
        if (dbType == EtlDbTypeEnum.ORACLE || dbType == EtlDbTypeEnum.DAMENG) {
            candidate = candidate.toUpperCase();
        } else if (dbType == EtlDbTypeEnum.MYSQL || dbType == EtlDbTypeEnum.POSTGRESQL
            || dbType == EtlDbTypeEnum.KINGBASE || dbType == EtlDbTypeEnum.OPENGAUSS) {
            candidate = candidate.toLowerCase();
        }
        int maxLength = maxIdentifierLength(dbType);
        // 清洗改变了原始表名：`缴费流水表`/`退款流水表`、`my-table`/`my_table` 会把不同表名映射为同名候选
        boolean sanitizedChanged = !sanitizedTableName.equals(baseTableName);
        if (!sanitizedChanged && candidate.length() <= maxLength) {
            return candidate;
        }
        // 短哈希基于原表名计算，长度不足上限时保留完整候选名，超长时截断后拼接哈希保证总长不超标
        String suffix = "_" + shortHash(baseTableName);
        int prefixLength = Math.min(candidate.length(), Math.max(0, maxLength - suffix.length()));
        return candidate.substring(0, prefixLength) + suffix;
    }

    /**
     * 目标库标识符最大长度
     *
     * @param dbType 目标数据库类型
     * @return 最大长度
     */
    private static int maxIdentifierLength(EtlDbTypeEnum dbType) {
        return switch (dbType) {
            case ORACLE -> 30;
            case MYSQL -> 64;
            case POSTGRESQL, KINGBASE, OPENGAUSS -> 63;
            default -> 128;
        };
    }

    /**
     * 计算原始名称的 SHA-256 短哈希（小写十六进制）
     *
     * @param value 原始名称
     * @return 短哈希
     */
    private static String shortHash(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (int i = 0; i < digest.length && hex.length() < PK_HASH_LENGTH; i++) {
                hex.append(Character.forDigit((digest[i] >> 4) & 0xF, 16))
                    .append(Character.forDigit(digest[i] & 0xF, 16));
            }
            return hex.substring(0, Math.min(PK_HASH_LENGTH, hex.length()));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }

    /**
     * 根据数据库类型为标识符加引号，并按目标库默认大小写规则转换
     * <p>
     * Oracle/达梦系默认将未加引号的标识符折叠为大写，故作为目标库时强制转大写；<br>
     * MySQL/PostgreSQL/人大金仓/华为高斯系默认将未加引号的标识符折叠为小写，故作为目标库时强制转小写
     * （从 Oracle/达梦源库同步时源端标识符通常为大写，需转小写避免目标库生成大写敏感标识符）；<br>
     * SQLServer 保持原样。<br>
     * 含特殊字符或非标识符规则字符时，按目标库语法加引号包裹。
     * </p>
     *
     * @param identifier 标识符（表名/字段名）
     * @param dbType     数据库类型
     * @return 加引号并按大小写规则转换后的标识符
     */
    private String quoteIdentifier(String identifier, EtlDbTypeEnum dbType) {
        if (identifier == null) {
            return "";
        }
        // Oracle/达梦：标识符强制转大写（Oracle 默认标识符不区分大小写，未加引号时折叠为大写）
        if (dbType == EtlDbTypeEnum.ORACLE || dbType == EtlDbTypeEnum.DAMENG) {
            return identifier.toUpperCase();
        }
        // MySQL/PG 系：标识符强制转小写（MySQL/PG 默认未加引号的标识符折叠为小写）
        // 从 Oracle/达梦源库（标识符默认大写）同步到 MySQL/PG 时，需转小写以匹配目标库默认行为
        if (dbType == EtlDbTypeEnum.MYSQL || dbType == EtlDbTypeEnum.POSTGRESQL
            || dbType == EtlDbTypeEnum.KINGBASE || dbType == EtlDbTypeEnum.OPENGAUSS) {
            identifier = identifier.toLowerCase();
        }
        // 普通标识符（字母/下划线/数字开头）无需加引号
        if (identifier.matches("^[a-zA-Z_][a-zA-Z0-9_]*$")) {
            return identifier;
        }
        // 含特殊字符或保留字时按目标库语法加引号
        return switch (dbType) {
            case MYSQL -> "`" + identifier + "`";
            case POSTGRESQL, OPENGAUSS, KINGBASE -> "\"" + identifier + "\"";
            case SQLSERVER -> "[" + identifier + "]";
            default -> identifier;
        };
    }

    /**
     * 根据数据库类型映射字段类型
     *
     * @param typeName      JDBC 类型名
     * @param columnSize    字段长度
     * @param decimalDigits 小数位数
     * @param dbType        目标数据库类型
     * @return 映射后的类型声明
     */
    private String mapColumnType(String typeName, int columnSize, int decimalDigits,
        EtlDbTypeEnum dbType) {
        String upper = typeName != null ? typeName.toUpperCase() : "";

        // 判断是否为 Oracle 系（Oracle/达梦），PG 系（PostgreSQL/人大金仓/华为高斯）
        boolean isOracleFamily = (dbType == EtlDbTypeEnum.ORACLE || dbType == EtlDbTypeEnum.DAMENG);
        boolean isPgFamily = (dbType == EtlDbTypeEnum.POSTGRESQL || dbType == EtlDbTypeEnum.KINGBASE
            || dbType == EtlDbTypeEnum.OPENGAUSS);

        // VARCHAR / CHAR / VARCHAR2 / NVARCHAR2
        // 源类型可能是 VARCHAR、VARCHAR2、NVARCHAR2、CHAR、NCHAR 等，需统一映射到目标库类型
        if (upper.contains("VARCHAR") || (upper.contains("CHAR") && !upper.contains("CLOB"))) {
            // 确定目标库的基础字符串类型
            String baseType;
            if (isOracleFamily) {
                // Oracle/达梦目标库：VARCHAR2/NVARCHAR2
                baseType = upper.contains("NCHAR") || upper.contains("NVARCHAR") ? "NVARCHAR2"
                    : "VARCHAR2";
            } else {
                // MySQL/PG/SQLServer 目标库：统一用 VARCHAR/CHAR
                baseType =
                    upper.contains("CHAR") && !upper.contains("VARCHAR") ? "CHAR" : "VARCHAR";
                // SQLServer 目标库用 NVARCHAR 承载 Unicode 变长字符（对应 Oracle NVARCHAR2 语义）
                if (dbType == EtlDbTypeEnum.SQLSERVER && upper.contains("VARCHAR")
                    && (upper.contains("NCHAR") || upper.contains("NVARCHAR"))) {
                    baseType = "NVARCHAR";
                }
            }
            // Oracle VARCHAR2 最大 4000 字节，超长降级为 CLOB
            if (isOracleFamily && columnSize > 4000) {
                return "CLOB";
            }
            // columnSize 为 0 时给安全默认值，避免生成 VARCHAR(0)
            int safeSize = columnSize > 0 ? columnSize : 255;
            return baseType + "(" + safeSize + ")";
        }
        // Oracle/达梦特有类型：NUMBER（需根据精度/小数位细分为 DECIMAL/INT/BIGINT）
        // 达梦 JDBC 驱动可能返回 "NUMBER" 或 "NUMERIC"，统一按 NUMBER 逻辑处理
        if (upper.equals("NUMBER")) {
            // 有小数位 -> DECIMAL(p,s)
            if (decimalDigits > 0) {
                if (isOracleFamily) {
                    return "NUMBER(" + columnSize + "," + decimalDigits + ")";
                }
                if (isPgFamily) {
                    return "NUMERIC(" + columnSize + "," + decimalDigits + ")";
                }
                return "DECIMAL(" + columnSize + "," + decimalDigits + ")";
            }
            // 无小数位：精度<=10 -> INT，>10 -> BIGINT
            if (columnSize > 0 && columnSize <= 10) {
                if (isOracleFamily) {
                    return "NUMBER(" + columnSize + ",0)";
                }
                if (isPgFamily) {
                    return "INTEGER";
                }
                return "INT";
            }
            if (columnSize > 10) {
                if (isOracleFamily) {
                    return "NUMBER(" + columnSize + ",0)";
                }
                return "BIGINT";
            }
            // columnSize 为 0（如 NUMBER 无精度），目标库用 DECIMAL 兜底；Oracle/达梦不得输出裸 NUMBER
            if (isOracleFamily) {
                return "NUMBER(38,0)";
            }
            if (isPgFamily) {
                return "NUMERIC(10,0)";
            }
            return "DECIMAL(10,0)";
        }
        // Oracle/达梦特有类型：NVARCHAR2/NCHAR2/NVARCHAR -> VARCHAR/CHAR
        if (upper.equals("NVARCHAR2") || upper.equals("NCHAR2") || upper.equals("NVARCHAR")) {
            int safeSize = columnSize > 0 ? columnSize : 255;
            if (isOracleFamily) {
                return upper + "(" + safeSize + ")";
            }
            if (dbType == EtlDbTypeEnum.SQLSERVER) {
                return "NVARCHAR(" + safeSize + ")";
            }
            // MySQL/PG 系统一律映射为 VARCHAR
            return "VARCHAR(" + safeSize + ")";
        }
        // Oracle/达梦特有类型：LONG -> TEXT（Oracle LONG 是变长字符类型，最大 2GB，非数值）
        if (upper.equals("LONG")) {
            if (isOracleFamily) {
                return "LONG";
            }
            if (dbType == EtlDbTypeEnum.MYSQL) {
                return "LONGTEXT";
            }
            if (isPgFamily) {
                return "TEXT";
            }
            if (dbType == EtlDbTypeEnum.SQLSERVER) {
                return "NVARCHAR(MAX)";
            }
            return "TEXT";
        }
        // Oracle/达梦特有类型：BFILE -> VARCHAR(255)（存文件路径）
        if (upper.equals("BFILE")) {
            if (isOracleFamily) {
                return "BFILE";
            }
            if (dbType == EtlDbTypeEnum.SQLSERVER) {
                return "NVARCHAR(255)";
            }
            return "VARCHAR(255)";
        }
        // Oracle/达梦特有类型：RAW -> BLOB/VARBINARY
        if (upper.equals("RAW")) {
            if (isOracleFamily) {
                return "RAW(" + (columnSize > 0 ? columnSize : 2000) + ")";
            }
            if (isPgFamily) {
                return "BYTEA";
            }
            if (dbType == EtlDbTypeEnum.SQLSERVER) {
                return "VARBINARY(MAX)";
            }
            return "BLOB";
        }
        // Oracle/达梦特有类型：LONG RAW -> BLOB
        if (upper.equals("LONG RAW")) {
            if (isPgFamily) {
                return "BYTEA";
            }
            if (dbType == EtlDbTypeEnum.SQLSERVER) {
                return "VARBINARY(MAX)";
            }
            if (isOracleFamily) {
                return "LONG RAW";
            }
            return "BLOB";
        }
        // DECIMAL / NUMERIC
        if (upper.contains("DECIMAL") || upper.contains("NUMERIC")) {
            String baseType = isOracleFamily ? "NUMBER" : (isPgFamily ? "NUMERIC" : "DECIMAL");
            if (decimalDigits > 0) {
                return baseType + "(" + columnSize + "," + decimalDigits + ")";
            }
            return baseType + "(" + columnSize + ")";
        }
        // INTEGER / INT（MySQL 驱动可能返回 "INT UNSIGNED"/"INTEGER UNSIGNED"，用 contains 匹配）
        if (upper.contains("INTEGER") || (upper.contains("INT") && !upper.contains("BIGINT"))) {
            return isOracleFamily ? "NUMBER(10,0)" : "INT";
        }
        // BIGINT（兼容 "BIGINT UNSIGNED"）
        if (upper.contains("BIGINT")) {
            return isOracleFamily ? "NUMBER(19,0)" : "BIGINT";
        }
        // BOOLEAN / BIT
        if (upper.equals("BOOLEAN") || upper.equals("BOOL")) {
            if (isOracleFamily) {
                return "NUMBER(1,0)";
            }
            if (dbType == EtlDbTypeEnum.MYSQL) {
                return "TINYINT(1)";
            }
            if (dbType == EtlDbTypeEnum.SQLSERVER) {
                return "BIT";
            }
            return "BOOLEAN";
        }
        if (upper.equals("BIT") && dbType != EtlDbTypeEnum.SQLSERVER) {
            if (isOracleFamily) {
                return "NUMBER(1,0)";
            }
            if (dbType == EtlDbTypeEnum.MYSQL) {
                return "TINYINT(1)";
            }
            return "BOOLEAN";
        }
        // TEXT / CLOB
        if (upper.contains("TEXT") || upper.contains("CLOB")) {
            if (isOracleFamily) {
                return "CLOB";
            }
            if (dbType == EtlDbTypeEnum.SQLSERVER) {
                return "NVARCHAR(MAX)";
            }
            if (dbType == EtlDbTypeEnum.MYSQL) {
                return "TEXT";
            }
            return "TEXT";
        }
        // BLOB / BINARY
        if (upper.contains("BLOB") || upper.contains("BINARY") || upper.contains("VARBINARY")) {
            if (isPgFamily) {
                return "BYTEA";
            }
            if (dbType == EtlDbTypeEnum.SQLSERVER) {
                return "VARBINARY(MAX)";
            }
            return "BLOB";
        }
        // DATE
        if (upper.equals("DATE")) {
            if (dbType == EtlDbTypeEnum.MYSQL) {
                return "DATETIME";
            }
            if (dbType == EtlDbTypeEnum.SQLSERVER) {
                return "DATETIME";
            }
            return "DATE";
        }
        // DATETIME
        if (upper.equals("DATETIME") || upper.equals("TIMESTAMP")) {
            if (dbType == EtlDbTypeEnum.MYSQL) {
                return "DATETIME";
            }
            if (dbType == EtlDbTypeEnum.SQLSERVER) {
                return "DATETIME";
            }
            if (isOracleFamily && decimalDigits > 0) {
                // 达梦 TIMESTAMP 精度上限为 6，Oracle 支持 0-9
                int fraction = dbType == EtlDbTypeEnum.DAMENG ? Math.min(decimalDigits, 6)
                    : decimalDigits;
                return "TIMESTAMP(" + fraction + ")";
            }
            return "TIMESTAMP";
        }
        // TINYINT / SMALLINT
        // 注意：MySQL 驱动返回的 typeName 可能带 UNSIGNED/ZEROFILL 修饰（如 "TINYINT UNSIGNED"），用 contains 匹配
        if (upper.contains("TINYINT")) {
            if (isOracleFamily) {
                return "NUMBER(3,0)";
            }
            if (dbType == EtlDbTypeEnum.POSTGRESQL || isPgFamily) {
                return "SMALLINT";
            }
            return "TINYINT";
        }
        if (upper.contains("SMALLINT")) {
            if (isOracleFamily) {
                return "NUMBER(5,0)";
            }
            return "SMALLINT";
        }
        // FLOAT / DOUBLE
        if (upper.equals("FLOAT")) {
            if (isOracleFamily) {
                return "FLOAT";
            }
            if (dbType == EtlDbTypeEnum.MYSQL) {
                return "FLOAT";
            }
            return "REAL";
        }
        if (upper.equals("DOUBLE") || upper.equals("REAL")) {
            if (isOracleFamily) {
                return "FLOAT";
            }
            if (dbType == EtlDbTypeEnum.MYSQL) {
                return "DOUBLE";
            }
            if (isPgFamily) {
                return "DOUBLE PRECISION";
            }
            return "FLOAT";
        }
        // JSON / JSONB
        if (upper.contains("JSON")) {
            if (dbType == EtlDbTypeEnum.MYSQL) {
                return "JSON";
            }
            if (isOracleFamily) {
                return "CLOB";
            }
            if (dbType == EtlDbTypeEnum.SQLSERVER) {
                return "NVARCHAR(MAX)";
            }
            return "JSONB";
        }
        // UUID
        if (upper.equals("UUID") || upper.equals("UNIQUEIDENTIFIER")) {
            if (dbType == EtlDbTypeEnum.POSTGRESQL || isPgFamily) {
                return "UUID";
            }
            if (dbType == EtlDbTypeEnum.SQLSERVER) {
                return "UNIQUEIDENTIFIER";
            }
            if (isOracleFamily) {
                return "VARCHAR2(36)";
            }
            return "VARCHAR(36)";
        }
        // ENUM
        if (upper.contains("ENUM")) {
            // 各库均用变长字符串承接枚举字面量，避免 DDL 语法差异
            if (isOracleFamily) {
                return "VARCHAR2(255)";
            }
            return "VARCHAR(255)";
        }
        // 兜底：OTHER 或未识别类型，按目标库映射为安全的通用文本类型，避免生成非法 DDL
        // （JDBC java.sql.Types.OTHER 常见于 PG 的 enum/json/uuid/复合类型、Oracle 的对象类型等）
        if (isOracleFamily) {
            return "CLOB";
        }
        if (dbType == EtlDbTypeEnum.SQLSERVER) {
            return "NVARCHAR(MAX)";
        }
        if (isPgFamily) {
            return "TEXT";
        }
        return "TEXT";
    }

    /**
     * 格式化字段默认值，按类型决定是否加引号
     *
     * <p>
     * 处理规则：
     * <ul>
     * <li>数值类型（INT/BIGINT/DECIMAL 等）：原样输出，不加引号（驱动返回带引号形式时去外层引号）</li>
     * <li>布尔类型：原样输出（TRUE/FALSE/0/1）</li>
     * <li>函数表达式（CURRENT_TIMESTAMP/NOW()/SYSDATE/SYSTIMESTAMP/LOCALTIMESTAMP 等）：原样输出，不加引号</li>
     * <li>字符串/日期时间类型：加单引号并转义内部单引号</li>
     * <li>已被单引号包裹的默认值（如 'SYSDATE'、'0'、'I'）：保持字符串字面量语义</li>
     * </ul>
     *
     * @param defaultValue JDBC 返回的默认值字符串
     * @param typeName     字段类型名
     * @return 格式化后的默认值片段
     */
    private String formatDefaultValue(String defaultValue, String typeName) {
        String trimmed = defaultValue.trim();
        String upper = typeName != null ? typeName.toUpperCase() : "";
        // 已被单引号包裹（JDBC 驱动常返回 'OTHER' 这种带引号形式），先取出内部字面量再处理
        boolean quoted = trimmed.startsWith("'") && trimmed.endsWith("'") && trimmed.length() >= 2;
        if (quoted) {
            trimmed = trimmed.substring(1, trimmed.length() - 1);
        }
        // 布尔类型
        if (upper.contains("BOOLEAN") || upper.contains("BOOL") || upper.equals("BIT")) {
            return quoted ? "'" + trimmed.replace("'", "''") + "'" : trimmed;
        }
        // 数值类型：INTEGER / BIGINT / SMALLINT / TINYINT / DECIMAL / NUMERIC / FLOAT / DOUBLE / REAL / NUMBER
        // 用 contains 匹配以兼容 MySQL 带 UNSIGNED/ZEROFILL 修饰的类型名（如 "TINYINT UNSIGNED"）
        if (upper.contains("INTEGER") || upper.contains("INT") || upper.contains("DECIMAL") || upper
            .contains("NUMERIC") || upper.contains("FLOAT") || upper.contains("DOUBLE")
            || upper
                .contains("REAL")
            || upper.contains("NUMBER")) {
            return trimmed;
        }
        // 已被单引号包裹的值保持字符串字面量语义（如 'SYSDATE'、'0'、'I'），不得误当函数
        if (quoted) {
            return "'" + trimmed.replace("'", "''") + "'";
        }
        // 函数表达式默认值（不加分号函数）：包含达梦/Oracle 日期时间函数 SYSDATE、SYSTIMESTAMP、LOCALTIMESTAMP
        String upperVal = trimmed.toUpperCase();
        if (upperVal.equals("CURRENT_TIMESTAMP") || upperVal.equals("CURRENT_DATE") || upperVal
            .equals("CURRENT_TIME") || upperVal.startsWith("NOW(")
            || upperVal
                .startsWith("CURRENT_TIMESTAMP(")
            || upperVal.equals("SYSDATE") || upperVal.equals("SYSTIMESTAMP")
            || upperVal.equals("LOCALTIMESTAMP") || upperVal.equals("NULL")
            || upperVal.equals("USER") || upperVal.equals("CURRENT_USER")) {
            return trimmed;
        }
        // 未识别表达式按字符串字面量加引号并转义内部单引号
        return "'" + trimmed.replace("'", "''") + "'";
    }

    @Override
    public SqlExecuteResult executeDdl(Long id, String tableName, Long targetDsId) {
        // 表名来源于路径参数，先做白名单校验，避免借表名拼出任意 DDL
        String safeTableName = validateTableName(tableName);
        // 1. 获取目标数据源，按目标库类型生成 DDL
        EtlDataSourceDO targetDs = getDataSourceOrThrow(targetDsId);
        assertJdbcDataSource(targetDs, "一键建表");
        String ddl = generateDdl(id, safeTableName, targetDs.getDbType().getValue());
        long startTime = System.currentTimeMillis();

        // 2. 将 DDL 脚本按分号拆分为单条语句（CREATE TABLE、COMMENT ON 等）逐条执行，
        //    避免整段一次性执行：Oracle 对语句末尾分号及多语句拼接会报 ORA-00922（选项缺失或无效）
        List<String> statements = splitSqlStatements(ddl);
        try (Connection conn = getDataSourceConnection(targetDs);
            Statement stmt = conn.createStatement()) {
            for (String singleSql : statements) {
                stmt.executeUpdate(singleSql);
            }
            SqlExecuteResult result = new SqlExecuteResult();
            result.setAffectedRows(0);
            List<String> messages = new ArrayList<>();
            messages.add("[CREATE] 表 " + safeTableName + " 已成功创建到目标数据源 " + targetDs.getName());
            result.setMessages(messages);
            saveHistory(targetDsId, targetDs.getName(), ddl, "CREATE", 1, 0, null, System
                .currentTimeMillis() - startTime);
            return result;
        } catch (SQLException e) {
            saveHistory(targetDsId, targetDs.getName(), ddl, "CREATE", 2, 0, e.getMessage(), System
                .currentTimeMillis() - startTime);
            throw new BadRequestException("一键建表失败：" + e.getMessage());
        }
    }

    @Override
    public SqlExecuteResult truncateTable(Long id, String tableName) {
        return executeTableMaintain(id, tableName, true);
    }

    @Override
    public SqlExecuteResult dropTable(Long id, String tableName) {
        return executeTableMaintain(id, tableName, false);
    }

    /**
     * 执行表级维护语句（清空表 / 删除表）
     *
     * @param id        数据源 ID
     * @param tableName 表名（前端传入，必须经白名单校验后方可拼接）
     * @param truncate  true：执行 TRUNCATE TABLE（清空表数据，保留表结构）；false：执行 DROP TABLE（删除表）
     * @return 执行结果（影响行数 + 执行消息）
     */
    private SqlExecuteResult executeTableMaintain(Long id, String tableName, boolean truncate) {
        EtlDataSourceDO dataSource = getDataSourceOrThrow(id);
        String capability = truncate ? "清空表" : "删除表";
        assertJdbcDataSource(dataSource, capability);
        // 表名来自前端参数，必须白名单校验后再拼接，避免 SQL 注入
        String safeTableName = validateTableName(tableName);
        String tableRef = buildTableRef(safeTableName, dataSource.getDbType());
        String sql = (truncate ? "TRUNCATE TABLE " : "DROP TABLE ") + tableRef;
        String sqlType = truncate ? "TRUNCATE" : "DROP";
        long startTime = System.currentTimeMillis();
        try (Connection conn = getDataSourceConnection(dataSource);
            Statement stmt = conn.createStatement()) {
            stmt.executeUpdate(sql);
            SqlExecuteResult result = new SqlExecuteResult();
            result.setAffectedRows(0);
            List<String> messages = new ArrayList<>();
            messages.add(String.format("[%s] 表 %s %s", sqlType, safeTableName,
                truncate ? "已清空" : "已删除"));
            result.setMessages(messages);
            saveHistory(id, dataSource.getName(), sql, sqlType, 1, 0, null, System
                .currentTimeMillis() - startTime);
            return result;
        } catch (SQLException e) {
            saveHistory(id, dataSource.getName(), sql, sqlType, 2, 0, e.getMessage(), System
                .currentTimeMillis() - startTime);
            throw new BadRequestException(capability + "失败：" + e.getMessage());
        }
    }

    /**
     * 校验表名合法性（白名单校验）
     * <p>
     * 仅允许字母、数字、下划线、$，以及用于 schema 限定的分隔点，且不允许以点开头、结尾或出现连续点。
     * </p>
     *
     * @param tableName 原始表名
     * @return 去除首尾空白后的合法表名
     */
    private String validateTableName(String tableName) {
        if (StrUtil.isBlank(tableName)) {
            throw new BadRequestException("表名不能为空");
        }
        String name = tableName.trim();
        if (name.length() > 256 || !name.matches("^[A-Za-z0-9_$]+(\\.[A-Za-z0-9_$]+)*$")) {
            throw new BadRequestException("表名不合法：" + tableName);
        }
        return name;
    }

    /**
     * 生成 SQL 中的表引用（schema.table 形式，逐段按目标库语法决定是否加引号）
     *
     * @param tableName 已校验的表名
     * @param dbType    数据库类型
     * @return 可直接拼接进 SQL 的表引用
     */
    private String buildTableRef(String tableName, EtlDbTypeEnum dbType) {
        StringBuilder sb = new StringBuilder();
        for (String part : tableName.split("\\.")) {
            if (sb.length() > 0) {
                sb.append('.');
            }
            sb.append(quoteNamePreserveCase(part, dbType));
        }
        return sb.toString();
    }

    /**
     * 为标识符加引号（保留原始大小写）
     * <p>
     * 与 {@link #quoteIdentifier(String, EtlDbTypeEnum)} 不同，此处不做大小写折叠：
     * 表名直接来源于元数据查询结果，保留原始大小写才能精确命中大小写敏感的表（如 MySQL/Linux 环境）。
     * </p>
     *
     * @param identifier 标识符
     * @param dbType     数据库类型
     * @return 标识符（必要时按目标库语法加引号）
     */
    private String quoteNamePreserveCase(String identifier, EtlDbTypeEnum dbType) {
        if (identifier == null) {
            return "";
        }
        // 普通标识符无需加引号
        if (identifier.matches("^[A-Za-z_][A-Za-z0-9_$]*$")) {
            return identifier;
        }
        return switch (dbType) {
            case MYSQL -> "`" + identifier + "`";
            case POSTGRESQL, OPENGAUSS, KINGBASE -> "\"" + identifier + "\"";
            case SQLSERVER -> "[" + identifier + "]";
            default -> "\"" + identifier + "\"";
        };
    }

    /**
     * 按分号拆分 SQL 脚本为语句列表
     * <p>
     * 拆分时会感知单引号字符串上下文，跳过字符串字面量内部的分号（如 COMMENT 注释中包含半角分号的场景），
     * 并正确处理 SQL 标准的单引号转义（''）。
     * </p>
     *
     * @param sql SQL 脚本（可包含多条以分号分隔的语句）
     * @return 拆分后的单条语句列表（已去除首尾空白，不含空语句）
     */
    private List<String> splitSqlStatements(String sql) {
        List<String> statements = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inString = false;
        for (int i = 0; i < sql.length(); i++) {
            char c = sql.charAt(i);
            if (c == '\'') {
                // 切换单引号字符串状态：相邻两个引号（'' 转义）会翻转两次回到原状态，无需特殊处理
                inString = !inString;
                current.append(c);
            } else if (c == ';' && !inString) {
                // 字符串外的分号视为语句分隔符
                String statement = current.toString().trim();
                if (!statement.isEmpty()) {
                    statements.add(statement);
                }
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        // 处理最后一段（脚本末尾可能无分号）
        String statement = current.toString().trim();
        if (!statement.isEmpty()) {
            statements.add(statement);
        }
        return statements;
    }
}

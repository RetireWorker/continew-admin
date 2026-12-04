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

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zaxxer.hikari.HikariDataSource;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import top.continew.admin.common.constant.GlobalConstants;
import top.continew.admin.common.util.SecureUtils;
import top.continew.admin.goview.config.GoviewDataSourceProperties;
import top.continew.admin.goview.enums.GoviewDataSourceTypeEnum;
import top.continew.admin.goview.exception.GoviewDataSourceConfigException;
import top.continew.admin.goview.exception.GoviewException;
import top.continew.admin.goview.mapper.GoviewDataSourceMapper;
import top.continew.admin.goview.mapper.GoviewDatasetMapper;
import top.continew.admin.goview.model.entity.GoviewDataSourceDO;
import top.continew.admin.goview.model.query.GoviewDataSourceQuery;
import top.continew.admin.goview.model.req.GoviewDataSourceReq;
import top.continew.admin.goview.model.req.GoviewDataSourceTestReq;
import top.continew.admin.goview.model.req.GoviewDataSourceUpdateReq;
import top.continew.admin.goview.model.resp.GoviewDataSourceResp;
import top.continew.admin.goview.model.resp.GoviewTableColumnResp;
import top.continew.admin.goview.model.resp.GoviewTestConnectionResp;
import top.continew.admin.goview.service.GoviewDataSourceService;
import top.continew.admin.goview.support.GoviewDataSourcePoolRegistry;
import top.continew.admin.goview.support.GoviewDataSourceUrlUtils;

import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLInvalidAuthorizationSpecException;
import java.sql.SQLTimeoutException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * GoView 外部数据源业务实现
 *
 * @author wyf
 * @since 5.0.0
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GoviewDataSourceServiceImpl implements GoviewDataSourceService {

    private static final long MAX_PAGE_SIZE = 100;
    private static final long TEST_CONNECTION_TIMEOUT_MS = 5000;
    private static final int MAX_TABLES = 1000;
    private static final String TEST_POOL_ID = "-1";
    private static final Set<String> MYSQL_SYSTEM_SCHEMAS = Set
        .of("information_schema", "mysql", "performance_schema", "sys");

    private final GoviewDataSourceMapper baseMapper;
    private final GoviewDatasetMapper datasetMapper;
    private final GoviewDataSourcePoolRegistry poolRegistry;
    private final GoviewDataSourceProperties properties;

    @Override
    public Page<GoviewDataSourceResp> page(GoviewDataSourceQuery query, Long tenantId) {
        long current = Math.max(Objects.requireNonNullElse(query.getPage(), 1), 1);
        long size = Math.min(Math.max(Objects.requireNonNullElse(query.getSize(), 10), 1),
            MAX_PAGE_SIZE);
        String keywords = StrUtil.trim(query.getKeywords());
        IPage<GoviewDataSourceDO> result =
            baseMapper.selectDataSourcePage(new Page<>(current, size), tenantId, keywords);
        Page<GoviewDataSourceResp> resp =
            new Page<>(result.getCurrent(), result.getSize(), result.getTotal());
        resp.setRecords(result.getRecords().stream().map(this::toResp).toList());
        return resp;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long create(GoviewDataSourceReq req, Long tenantId, Long userId) {
        this.validateUrl(req.getDbType(), req.getJdbcUrl());
        this.checkCodeUnique(req.getCode(), tenantId, null);
        if (StrUtil.isBlank(req.getPassword())) {
            throw GoviewException.business("密码不能为空");
        }
        GoviewDataSourceDO dataSource = new GoviewDataSourceDO();
        dataSource.setTenantId(tenantId);
        this.fill(dataSource, req);
        dataSource.setPassword(this.decrypt(req.getPassword()));
        dataSource.setCreateUser(userId);
        dataSource.setCreateTime(LocalDateTime.now(GlobalConstants.DEFAULT_ZONE_ID));
        dataSource.setDeleted(0L);
        baseMapper.insert(dataSource);
        return dataSource.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(GoviewDataSourceUpdateReq req, Long tenantId, Long userId) {
        GoviewDataSourceDO existing = this.getOwned(req.getId(), tenantId);
        this.validateUrl(req.getDbType(), req.getJdbcUrl());
        this.checkCodeUnique(req.getCode(), tenantId, req.getId());
        GoviewDataSourceDO update = new GoviewDataSourceDO();
        update.setId(req.getId());
        update.setTenantId(tenantId);
        this.fill(update, req);
        // 留空表示不修改，不能以空串覆盖已存密码
        update.setPassword(StrUtil.isBlank(req.getPassword())
            ? existing.getPassword()
            : this.decrypt(req.getPassword()));
        update.setUpdateUser(userId);
        update.setUpdateTime(LocalDateTime.now(GlobalConstants.DEFAULT_ZONE_ID));
        int updated = baseMapper.updateById(update);
        if (updated == 0) {
            throw GoviewException.of(404, "数据源不存在");
        }
        poolRegistry.evict(req.getId());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id, Long tenantId, Long userId) {
        this.getOwned(id, tenantId);
        long references = datasetMapper.countByDatasource(tenantId, id);
        if (references > 0) {
            throw GoviewException.business("该数据源被 " + references + " 个数据集引用，无法删除");
        }
        int deleted = baseMapper.markDeleted(id, tenantId, userId, LocalDateTime
            .now(GlobalConstants.DEFAULT_ZONE_ID));
        if (deleted == 0) {
            throw GoviewException.of(404, "数据源不存在");
        }
        poolRegistry.evict(id);
    }

    @Override
    public GoviewTestConnectionResp testConnection(GoviewDataSourceTestReq req, Long tenantId) {
        GoviewDataSourceDO saved = req.getDatasourceId() == null
            ? null
            : this.getOwned(req.getDatasourceId(), tenantId);
        String password;
        if (StrUtil.isNotBlank(req.getPassword())) {
            password = this.decrypt(req.getPassword());
        } else if (saved != null) {
            password = saved.getPassword();
        } else {
            throw GoviewException.business("密码不能为空");
        }
        GoviewDataSourceDO dataSource = new GoviewDataSourceDO();
        dataSource.setId(saved == null ? Long.valueOf(TEST_POOL_ID) : saved.getId());
        dataSource.setDbType(req.getDbType());
        dataSource.setJdbcUrl(req.getJdbcUrl());
        dataSource.setUsername(req.getUsername());
        dataSource.setPassword(password);
        dataSource.setPoolSize(req.getPoolSize());
        dataSource.setQueryTimeout(req.getQueryTimeout());
        return this.test(dataSource);
    }

    @Override
    public GoviewTestConnectionResp testConnection(Long id, Long tenantId) {
        return this.test(this.getOwned(id, tenantId));
    }

    @Override
    public List<String> listTables(Long id, Long tenantId) {
        GoviewDataSourceDO dataSource = this.getOwned(id, tenantId);
        this.validateUrl(dataSource.getDbType(), dataSource.getJdbcUrl());
        try (Connection connection = poolRegistry.getOrCreate(dataSource).getConnection()) {
            DatabaseMetaData metaData = connection.getMetaData();
            String catalog = this.resolveCatalog(connection, dataSource.getDbType());
            String schema = this.resolveSchema(connection, dataSource.getDbType());
            List<String> tables = new ArrayList<>();
            try (ResultSet resultSet = metaData.getTables(catalog, schema, "%", new String[] {
                "TABLE", "VIEW"})) {
                while (resultSet.next() && tables.size() < MAX_TABLES) {
                    String table = resultSet.getString("TABLE_NAME");
                    if (StrUtil.isNotBlank(table) && !this.isSystemTable(dataSource
                        .getDbType(), table)) {
                        tables.add(table);
                    }
                }
            }
            tables.sort(String.CASE_INSENSITIVE_ORDER);
            return tables;
        } catch (SQLException e) {
            log.warn("读取 GoView 数据源表清单失败：dataSourceId={}", id, e);
            throw GoviewException.business("读取数据源表清单失败，请检查连接配置");
        }
    }

    @Override
    public List<GoviewTableColumnResp> listColumns(Long id, String table, Long tenantId) {
        GoviewDataSourceDO dataSource = this.getOwned(id, tenantId);
        this.validateUrl(dataSource.getDbType(), dataSource.getJdbcUrl());
        try (Connection connection = poolRegistry.getOrCreate(dataSource).getConnection()) {
            DatabaseMetaData metaData = connection.getMetaData();
            String catalog = this.resolveCatalog(connection, dataSource.getDbType());
            String schema = this.resolveSchema(connection, dataSource.getDbType());
            List<GoviewTableColumnResp> columns = new ArrayList<>();
            try (ResultSet resultSet = metaData.getColumns(catalog, schema, table, "%")) {
                while (resultSet.next()) {
                    if (!table.equals(resultSet.getString("TABLE_NAME"))) {
                        continue;
                    }
                    columns.add(new GoviewTableColumnResp(resultSet.getString("COLUMN_NAME"),
                        resultSet.getString("TYPE_NAME")));
                }
            }
            return columns;
        } catch (SQLException e) {
            log.warn("读取 GoView 数据源字段失败：dataSourceId={}, table={}", id, table, e);
            throw GoviewException.business("读取数据源表字段失败，请检查连接配置");
        }
    }

    private GoviewTestConnectionResp test(GoviewDataSourceDO dataSource) {
        try {
            this.validateUrl(dataSource.getDbType(), dataSource.getJdbcUrl());
            try (HikariDataSource pool = poolRegistry
                .createStandalone(dataSource, TEST_CONNECTION_TIMEOUT_MS);
                Connection connection = pool.getConnection()) {
                connection.getMetaData().getDatabaseProductName();
            }
            return new GoviewTestConnectionResp(true, "连接成功");
        } catch (GoviewDataSourceConfigException e) {
            return new GoviewTestConnectionResp(false, e.getMessage());
        } catch (Exception e) {
            log.warn("GoView 数据源连接测试失败：dataSourceId={}", dataSource.getId(), e);
            return new GoviewTestConnectionResp(false, this.describe(e));
        }
    }

    private void fill(GoviewDataSourceDO dataSource, GoviewDataSourceReq req) {
        dataSource.setName(req.getName().trim());
        dataSource.setCode(req.getCode().trim());
        dataSource.setDbType(req.getDbType());
        dataSource.setJdbcUrl(req.getJdbcUrl().trim());
        dataSource.setUsername(req.getUsername().trim());
        dataSource.setPoolSize(req.getPoolSize());
        dataSource.setQueryTimeout(req.getQueryTimeout());
        dataSource.setStatus(req.getStatus());
        dataSource.setRemarks(req.getRemarks());
    }

    private void validateUrl(GoviewDataSourceTypeEnum dbType, String jdbcUrl) {
        GoviewDataSourceUrlUtils.validate(dbType, jdbcUrl, properties.getAllowedNetworks());
    }

    private void checkCodeUnique(String code, Long tenantId, Long excludeId) {
        if (baseMapper.countByCode(tenantId, code.trim(), excludeId) > 0) {
            throw GoviewException.business("数据源编码已存在");
        }
    }

    private GoviewDataSourceDO getOwned(Long id, Long tenantId) {
        GoviewDataSourceDO dataSource = baseMapper.selectByIdAndTenant(id, tenantId);
        if (dataSource == null) {
            log.warn("GoView 数据源不存在或不属于当前租户：dataSourceId={}, tenantId={}", id, tenantId);
            throw GoviewException.of(404, "数据源不存在");
        }
        return dataSource;
    }

    private String decrypt(String cipherText) {
        try {
            return SecureUtils.decryptPasswordByRsaPrivateKey(cipherText, "密码解密失败");
        } catch (RuntimeException e) {
            log.warn("GoView 数据源密码解密失败", e);
            throw GoviewException.business("密码解密失败，请刷新页面后重试");
        }
    }

    private String describe(Throwable throwable) {
        Set<Throwable> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        Throwable current = throwable;
        while (current != null && visited.add(current)) {
            if (current instanceof SQLInvalidAuthorizationSpecException) {
                return "账号或密码错误";
            }
            if (current instanceof SQLTimeoutException
                || current instanceof SocketTimeoutException) {
                return "连接超时";
            }
            if (current instanceof UnknownHostException) {
                return "数据库地址无法解析";
            }
            if (current instanceof SQLException sqlException) {
                String state = sqlException.getSQLState();
                if (state != null && state.startsWith("28")) {
                    return "账号或密码错误";
                }
                if ("08S01".equals(state) || "08001".equals(state)) {
                    return "无法连接数据库，请检查地址、端口与网络";
                }
            }
            current = current.getCause();
        }
        return "连接失败，请检查地址、账号和密码";
    }

    private String resolveCatalog(Connection connection, GoviewDataSourceTypeEnum dbType)
        throws SQLException {
        return dbType == GoviewDataSourceTypeEnum.MYSQL ? connection.getCatalog() : null;
    }

    private String resolveSchema(Connection connection, GoviewDataSourceTypeEnum dbType) {
        if (dbType == GoviewDataSourceTypeEnum.MYSQL) {
            return null;
        }
        try {
            String schema = connection.getSchema();
            if (StrUtil.isNotBlank(schema)) {
                return schema;
            }
        } catch (SQLException | AbstractMethodError e) {
            log.debug("当前驱动不支持 getSchema，回落到用户名作为 schema");
        }
        try {
            return connection.getMetaData().getUserName();
        } catch (SQLException e) {
            return null;
        }
    }

    private boolean isSystemTable(GoviewDataSourceTypeEnum dbType, String table) {
        String lowerCase = table.toLowerCase(Locale.ROOT);
        return switch (dbType) {
            case MYSQL -> MYSQL_SYSTEM_SCHEMAS.contains(lowerCase);
            case POSTGRESQL -> lowerCase.startsWith("pg_") || "information_schema"
                .equals(lowerCase);
            default -> false;
        };
    }

    private GoviewDataSourceResp toResp(GoviewDataSourceDO dataSource) {
        GoviewDataSourceResp resp = new GoviewDataSourceResp();
        resp.setId(dataSource.getId());
        resp.setName(dataSource.getName());
        resp.setCode(dataSource.getCode());
        resp.setDbType(dataSource.getDbType());
        resp.setJdbcUrl(dataSource.getJdbcUrl());
        resp.setUsername(dataSource.getUsername());
        resp.setHasPassword(StrUtil.isNotBlank(dataSource.getPassword()));
        resp.setPoolSize(dataSource.getPoolSize());
        resp.setQueryTimeout(dataSource.getQueryTimeout());
        resp.setStatus(dataSource.getStatus());
        resp.setRemarks(dataSource.getRemarks());
        resp.setCreateTime(dataSource.getCreateTime());
        resp.setUpdateTime(dataSource.getUpdateTime());
        return resp;
    }
}

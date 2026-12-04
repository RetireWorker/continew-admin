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

package top.continew.admin.goview.support;

import cn.hutool.core.util.StrUtil;
import com.zaxxer.hikari.HikariDataSource;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterUtils;
import org.springframework.jdbc.core.namedparam.ParsedSql;
import org.springframework.jdbc.support.JdbcUtils;
import org.springframework.stereotype.Component;
import top.continew.admin.goview.config.GoviewDataSourceProperties;
import top.continew.admin.goview.exception.GoviewException;
import top.continew.admin.goview.model.entity.GoviewDataSourceDO;
import top.continew.admin.goview.model.entity.GoviewDatasetDO;
import top.continew.admin.goview.model.req.GoviewDatasetParamReq;
import top.continew.admin.goview.model.resp.GoviewDatasetPreviewResp;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.SQLTimeoutException;
import java.sql.SQLTransientConnectionException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * GoView 数据集执行器
 *
 * <p>
 * 执行前复核 SQL 结构与数据源网段，使用命名参数绑定并设置查询超时、最大行数与抓取批量；
 * 结果为空时仍返回列元信息，超过行数上限时截断并标记。
 * </p>
 *
 * @author wyf
 * @since 5.0.0
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class GoviewDatasetExecutor {

    private static final int FETCH_SIZE = 500;
    private static final int DEFAULT_MAX_ROWS = 2000;
    private static final int DEFAULT_QUERY_TIMEOUT = 30;
    private static final int MAX_LOGGED_SQL_LENGTH = 2000;

    private final GoviewDataSourcePoolRegistry poolRegistry;
    private final GoviewDataSourceProperties properties;

    /**
     * 执行数据集查询。
     *
     * @param dataSource 数据源
     * @param dataset    数据集
     * @param params     请求参数
     * @return 查询结果，含列元信息、数据行与截断标记
     */
    public GoviewDatasetPreviewResp execute(GoviewDataSourceDO dataSource,
        GoviewDatasetDO dataset, Map<String, Object> params) {
        List<GoviewDatasetParamReq> declared = GoviewDatasetParamUtils
            .parse(dataset.getParamsJson());
        GoviewDatasetSqlValidator.validate(dataset.getSqlText(), GoviewDatasetParamUtils
            .names(declared));
        GoviewDataSourceUrlUtils.validate(dataSource.getDbType(), dataSource.getJdbcUrl(),
            properties.getAllowedNetworks());
        Map<String, Object> resolved = GoviewDatasetParamUtils.resolve(declared, params);
        HikariDataSource pool = poolRegistry.getOrCreate(dataSource);
        int maxRows = dataset.getMaxRows() == null ? DEFAULT_MAX_ROWS : dataset.getMaxRows();
        int queryTimeout = dataSource.getQueryTimeout() == null
            ? DEFAULT_QUERY_TIMEOUT
            : dataSource.getQueryTimeout();
        try {
            return this.query(pool, dataset.getSqlText(), resolved, maxRows, queryTimeout);
        } catch (GoviewException e) {
            throw e;
        } catch (RuntimeException e) {
            throw this.translate(dataset, dataSource, e);
        }
    }

    private GoviewDatasetPreviewResp query(HikariDataSource pool, String sqlText,
        Map<String, Object> params, int maxRows, int queryTimeout) {
        MapSqlParameterSource source = new MapSqlParameterSource();
        params.forEach(source::addValue);
        ParsedSql parsedSql = NamedParameterUtils.parseSqlStatement(sqlText);
        String sql = NamedParameterUtils.substituteNamedParameters(parsedSql, source);
        Object[] values = NamedParameterUtils.buildValueArray(parsedSql, source, null);
        JdbcTemplate jdbcTemplate = new JdbcTemplate(pool);
        return jdbcTemplate.query(connection -> {
            PreparedStatement statement = connection.prepareStatement(sql);
            statement.setQueryTimeout(queryTimeout);
            statement.setFetchSize(FETCH_SIZE);
            statement.setMaxRows(maxRows + 1);
            for (int i = 0; i < values.length; i++) {
                if (values[i] == null) {
                    statement.setNull(i + 1, Types.VARCHAR);
                } else {
                    statement.setObject(i + 1, values[i]);
                }
            }
            return statement;
        }, (ResultSetExtractor<GoviewDatasetPreviewResp>) resultSet -> this.extract(resultSet,
            maxRows));
    }

    private GoviewDatasetPreviewResp extract(ResultSet resultSet, int maxRows) throws SQLException {
        ResultSetMetaData metaData = resultSet.getMetaData();
        int columnCount = metaData.getColumnCount();
        List<GoviewDatasetPreviewResp.Column> columns = new ArrayList<>(columnCount);
        List<String> names = new ArrayList<>(columnCount);
        Set<String> usedNames = new HashSet<>();
        for (int i = 1; i <= columnCount; i++) {
            String label = metaData.getColumnLabel(i);
            if (StrUtil.isBlank(label)) {
                label = metaData.getColumnName(i);
            }
            String name = uniqueName(label, usedNames);
            names.add(name);
            columns.add(new GoviewDatasetPreviewResp.Column(name, metaData.getColumnTypeName(i)));
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        boolean truncated = false;
        while (resultSet.next()) {
            if (rows.size() >= maxRows) {
                truncated = true;
                break;
            }
            Map<String, Object> row = new LinkedHashMap<>(columnCount);
            for (int i = 1; i <= columnCount; i++) {
                row.put(names.get(i - 1), normalize(JdbcUtils.getResultSetValue(resultSet, i)));
            }
            rows.add(row);
        }
        return GoviewDatasetPreviewResp.builder()
            .columns(columns)
            .rows(rows)
            .truncated(truncated)
            .build();
    }

    private GoviewException translate(GoviewDatasetDO dataset, GoviewDataSourceDO dataSource,
        RuntimeException e) {
        Throwable cause = NestedExceptionUtils.getMostSpecificCause(e);
        if (cause instanceof SQLTransientConnectionException) {
            return GoviewException.of(429, "数据源繁忙，请稍后重试");
        }
        if (this.isTimeout(cause)) {
            return GoviewException.business("查询超时，请缩小查询范围或调大数据源超时时间");
        }
        log.warn("GoView 数据集执行失败：datasetId={}, dataSourceId={}, sql={}", dataset.getId(),
            dataSource.getId(), StrUtil.subPre(dataset.getSqlText(), MAX_LOGGED_SQL_LENGTH), e);
        return GoviewException.business("查询执行失败，请检查 SQL 与数据源配置");
    }

    private boolean isTimeout(Throwable cause) {
        if (cause instanceof SQLTimeoutException) {
            return true;
        }
        if (cause instanceof SQLException sqlException && "HY008".equals(sqlException
            .getSQLState())) {
            return true;
        }
        String message = cause.getMessage();
        if (message == null) {
            return false;
        }
        String lowerCase = message.toLowerCase(Locale.ROOT);
        return lowerCase.contains("timeout") || lowerCase.contains("timed out");
    }

    private String uniqueName(String label, Set<String> usedNames) {
        String base = StrUtil.blankToDefault(label, "column");
        String name = base;
        int suffix = 2;
        while (!usedNames.add(name)) {
            name = base + "_" + suffix;
            suffix++;
        }
        return name;
    }

    private Object normalize(Object value) {
        if (value instanceof Timestamp timestamp) {
            return timestamp.toLocalDateTime();
        }
        if (value instanceof java.sql.Date date) {
            return date.toLocalDate();
        }
        if (value instanceof java.sql.Time time) {
            return time.toLocalTime();
        }
        if (value instanceof LocalDateTime || value instanceof LocalDate) {
            return value;
        }
        return value;
    }

}

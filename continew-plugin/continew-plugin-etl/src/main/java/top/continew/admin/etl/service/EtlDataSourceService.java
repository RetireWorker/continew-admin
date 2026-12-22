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

import top.continew.admin.common.base.service.BaseService;
import top.continew.admin.etl.model.entity.EtlDataSourceDO;
import top.continew.admin.etl.model.query.EtlDataSourceQuery;
import top.continew.admin.etl.model.req.EtlDataSourceReq;
import top.continew.admin.etl.model.resp.EtlDataSourceResp;
import top.continew.admin.etl.model.resp.SqlExecuteResult;
import top.continew.admin.etl.model.resp.SqlQueryResult;
import top.continew.starter.data.service.IService;

import java.util.List;
import java.util.Map;

/**
 * ETL 数据源业务接口
 *
 * @author continew
 * @since 2026/7/21
 */
public interface EtlDataSourceService
    extends BaseService<EtlDataSourceResp, EtlDataSourceResp, EtlDataSourceQuery, EtlDataSourceReq>,
    IService<EtlDataSourceDO> {

    /**
     * 测试数据源连接参数
     *
     * @param id 数据源 ID
     * @return 测试结果
     */
    Map<String, Object> testConnection(Long id);

    /**
     * 更新数据源启停状态
     *
     * @param id     数据源 ID
     * @param status 目标状态（1：启用；2：禁用）
     */
    void updateStatus(Long id, Integer status);

    /**
     * 复制数据源
     *
     * @param id 源数据源 ID
     * @return 新数据源 ID
     */
    Long copy(Long id);

    /**
     * 查询数据源下的表列表
     *
     * @param id 数据源 ID
     * @return 表名列表
     */
    List<String> listTables(Long id);

    /**
     * 查询表字段结构
     *
     * @param id        数据源 ID
     * @param tableName 表名
     * @return 字段信息列表
     */
    List<Map<String, Object>> listColumns(Long id, String tableName);

    /**
     * 解析 SQL 查询的列名列表（不拉取数据行，仅获取元数据）
     *
     * @param id  数据源 ID
     * @param sql 查询 SQL
     * @return 列名列表
     */
    List<String> listSqlColumns(Long id, String sql);

    /**
     * 执行查询 SQL（SELECT），返回结果集
     *
     * @param id  数据源 ID
     * @param sql 查询 SQL
     * @return 查询结果（列名 + 行数据 + 影响行数）
     */
    SqlQueryResult executeQuery(Long id, String sql);

    /**
     * 执行 DML/DDL SQL（INSERT/UPDATE/DELETE/CREATE/ALTER/DROP），支持多语句分号分隔
     *
     * @param id             数据源 ID
     * @param sql            要执行的 SQL（可含多条语句）
     * @param allowDangerous 是否允许执行 DROP/TRUNCATE 等危险语句（false 时拒绝）
     * @return 执行结果（影响行数 + 每条语句的执行消息）
     */
    SqlExecuteResult executeSql(Long id, String sql, boolean allowDangerous);

    /**
     * 执行 DML/DDL SQL，默认拒绝 DROP/TRUNCATE 等危险语句
     *
     * @param id  数据源 ID
     * @param sql 要执行的 SQL（可含多条语句）
     * @return 执行结果（影响行数 + 每条语句的执行消息）
     */
    default SqlExecuteResult executeSql(Long id, String sql) {
        return executeSql(id, sql, false);
    }

    /**
     * 生成指定表的 DDL 建表语句（按源数据源类型生成）
     *
     * @param id        数据源 ID
     * @param tableName 表名
     * @return DDL 语句
     */
    String generateDdl(Long id, String tableName);

    /**
     * 生成指定表的 DDL 建表语句（按指定目标数据库类型生成，支持跨库类型映射）
     *
     * @param id           数据源 ID
     * @param tableName    表名
     * @param targetDbType 目标数据库类型（可为空，为空时按源库类型生成）
     * @return DDL 语句
     */
    String generateDdl(Long id, String tableName, String targetDbType);

    /**
     * 一键建表：将源数据源的表结构复制到目标数据源
     *
     * @param id         源数据源 ID
     * @param tableName  表名
     * @param targetDsId 目标数据源 ID
     * @return 执行结果
     */
    SqlExecuteResult executeDdl(Long id, String tableName, Long targetDsId);

    /**
     * 清空表数据（TRUNCATE TABLE，保留表结构）
     *
     * @param id        数据源 ID
     * @param tableName 表名
     * @return 执行结果
     */
    SqlExecuteResult truncateTable(Long id, String tableName);

    /**
     * 删除表（DROP TABLE，表结构与数据一并删除）
     *
     * @param id        数据源 ID
     * @param tableName 表名
     * @return 执行结果
     */
    SqlExecuteResult dropTable(Long id, String tableName);

    /**
     * 查询指定表的主键字段列表
     * <p>
     * 通过 JDBC DatabaseMetaData.getPrimaryKeys 读取表的主键字段，
     * 用于 UPSERT 模式自动填充目标表主键，避免用户手动填写。
     *
     * @param id        数据源 ID
     * @param tableName 表名
     * @return 主键字段名列表（无主键时返回空列表）
     */
    List<String> listPrimaryKeys(Long id, String tableName);
}

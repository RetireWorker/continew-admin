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

package top.continew.admin.etl.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import top.continew.admin.etl.annotation.ConditionalOnEnabledEtl;
import top.continew.admin.etl.model.resp.SqlExecuteResult;
import top.continew.admin.etl.service.EtlDataSourceService;

import java.util.List;
import java.util.Map;

/**
 * 元数据浏览 API
 *
 * @author continew
 * @since 2026/7/24
 */
@Tag(name = "元数据浏览 API")
@RestController
@ConditionalOnEnabledEtl
@RequestMapping("/etl/metadata")
public class MetadataController {

    private final EtlDataSourceService dataSourceService;

    /**
     * 构造函数注入数据源服务
     *
     * @param dataSourceService 数据源服务
     */
    public MetadataController(EtlDataSourceService dataSourceService) {
        this.dataSourceService = dataSourceService;
    }

    /**
     * 查询数据源下的表列表
     *
     * @param id 数据源 ID
     * @return 表名列表
     */
    @Operation(summary = "查询表列表", description = "查询指定数据源下的表列表")
    @Parameter(name = "id", description = "数据源 ID", example = "1", in = ParameterIn.PATH)
    @SaCheckPermission("etl:metadata:list")
    @GetMapping("/{id}/tables")
    public List<String> listTables(@PathVariable Long id) {
        return dataSourceService.listTables(id);
    }

    /**
     * 查询表字段结构
     *
     * @param id        数据源 ID
     * @param tableName 表名
     * @return 字段信息列表
     */
    @Operation(summary = "查询表字段", description = "查询指定表的字段结构信息")
    @SaCheckPermission("etl:metadata:list")
    @GetMapping("/{id}/tables/{tableName}/columns")
    public List<Map<String, Object>> listColumns(@PathVariable Long id,
        @PathVariable String tableName) {
        return dataSourceService.listColumns(id, tableName);
    }

    /**
     * 生成 DDL 建表语句
     *
     * @param id           数据源 ID
     * @param tableName    表名
     * @param targetDbType 目标数据库类型（可选，为空时按源库类型生成）
     * @return DDL 语句
     */
    @Operation(summary = "生成 DDL", description = "根据表结构生成 CREATE TABLE DDL 语句，支持指定目标数据库类型进行跨库类型映射")
    @SaCheckPermission("etl:metadata:ddl")
    @GetMapping("/{id}/tables/{tableName}/ddl")
    public String generateDdl(@PathVariable Long id,
        @PathVariable String tableName,
        @RequestParam(required = false) String targetDbType) {
        return dataSourceService.generateDdl(id, tableName, targetDbType);
    }

    /**
     * 一键建表到目标数据源
     *
     * @param id         源数据源 ID
     * @param tableName  表名
     * @param targetDsId 目标数据源 ID
     * @return 执行结果
     */
    @Operation(summary = "一键建表", description = "将源数据源的表结构一键创建到目标数据源")
    @SaCheckPermission("etl:metadata:execute")
    @PostMapping("/{id}/tables/{tableName}/execute")
    public SqlExecuteResult executeDdl(@PathVariable Long id,
        @PathVariable String tableName,
        @RequestParam Long targetDsId) {
        return dataSourceService.executeDdl(id, tableName, targetDsId);
    }

    /**
     * 清空表数据
     *
     * @param id        数据源 ID
     * @param tableName 表名
     * @return 执行结果
     */
    @Operation(summary = "清空表", description = "清空指定表的全部数据（TRUNCATE TABLE，保留表结构）")
    @SaCheckPermission("etl:metadata:truncate")
    @PostMapping("/{id}/tables/{tableName}/truncate")
    public SqlExecuteResult truncateTable(@PathVariable Long id,
        @PathVariable String tableName) {
        return dataSourceService.truncateTable(id, tableName);
    }

    /**
     * 删除表
     *
     * @param id        数据源 ID
     * @param tableName 表名
     * @return 执行结果
     */
    @Operation(summary = "删除表", description = "删除指定表（DROP TABLE，表结构与数据一并删除）")
    @SaCheckPermission("etl:metadata:drop")
    @DeleteMapping("/{id}/tables/{tableName}")
    public SqlExecuteResult dropTable(@PathVariable Long id, @PathVariable String tableName) {
        return dataSourceService.dropTable(id, tableName);
    }
}

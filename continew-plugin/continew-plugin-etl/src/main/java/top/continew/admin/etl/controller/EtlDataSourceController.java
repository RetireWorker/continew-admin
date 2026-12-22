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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import top.continew.admin.common.base.controller.BaseController;
import top.continew.admin.etl.annotation.ConditionalOnEnabledEtl;
import top.continew.admin.etl.model.query.EtlDataSourceQuery;
import top.continew.admin.etl.model.req.EtlDataSourceReq;
import top.continew.admin.etl.model.req.EtlDataSourceStatusReq;
import top.continew.admin.etl.model.req.SqlExecuteReq;
import top.continew.admin.etl.model.resp.EtlDataSourceResp;
import top.continew.admin.etl.model.resp.SqlExecuteResult;
import top.continew.admin.etl.model.resp.SqlQueryResult;
import top.continew.admin.etl.service.EtlDataSourceService;
import top.continew.starter.extension.crud.annotation.CrudRequestMapping;
import top.continew.starter.extension.crud.enums.Api;

import java.util.List;
import java.util.Map;

/**
 * ETL 数据源管理 API
 *
 * @author continew
 * @since 2026/7/21
 */
@Tag(name = "ETL 数据源管理 API")
@RestController
@ConditionalOnEnabledEtl
@CrudRequestMapping(value = "/etl/datasource",
    api = {Api.PAGE, Api.GET, Api.CREATE, Api.UPDATE, Api.DELETE})
public class EtlDataSourceController extends
    BaseController<EtlDataSourceService, EtlDataSourceResp, EtlDataSourceResp, EtlDataSourceQuery, EtlDataSourceReq> {

    @Operation(summary = "测试数据源连接", description = "测试数据源连接是否可用；非 JDBC 数据源校验扩展配置完整性")
    @Parameter(name = "id", description = "数据源 ID", example = "1", in = ParameterIn.PATH)
    @SaCheckPermission("etl:datasource:test")
    @PostMapping("/{id}/test")
    public Map<String, Object> testConnection(@PathVariable Long id) {
        return baseService.testConnection(id);
    }

    @Operation(summary = "复制数据源", description = "复制指定数据源的全部配置，新数据源编码追加 _copy 后缀")
    @Parameter(name = "id", description = "数据源 ID", example = "1", in = ParameterIn.PATH)
    @SaCheckPermission("etl:datasource:create")
    @PostMapping("/{id}/copy")
    public Long copy(@PathVariable Long id) {
        return baseService.copy(id);
    }

    /**
     * 批量删除数据源
     *
     * @param ids 数据源 ID 列表
     */
    @Operation(summary = "批量删除数据源", description = "批量删除数据源；被任务引用的数据源不允许删除")
    @SaCheckPermission("etl:datasource:delete")
    @PostMapping("/batch/delete")
    public void batchDelete(@RequestBody List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        baseService.delete(ids);
    }

    @Operation(summary = "启停数据源", description = "启用或禁用数据源")
    @Parameter(name = "id", description = "数据源 ID", example = "1", in = ParameterIn.PATH)
    @SaCheckPermission("etl:datasource:update")
    @PatchMapping("/{id}/status")
    public void updateStatus(@PathVariable Long id, @RequestBody EtlDataSourceStatusReq req) {
        baseService.updateStatus(id, req.getStatus());
    }

    @Operation(summary = "查询表列表", description = "查询数据源下的表列表")
    @Parameter(name = "id", description = "数据源 ID", example = "1", in = ParameterIn.PATH)
    @SaCheckPermission("etl:datasource:list")
    @GetMapping("/{id}/tables")
    public List<String> listTables(@PathVariable Long id) {
        return baseService.listTables(id);
    }

    @Operation(summary = "查询表字段", description = "查询指定表的字段结构")
    @SaCheckPermission("etl:datasource:list")
    @GetMapping("/{id}/tables/{tableName}/columns")
    public List<Map<String, Object>> listColumns(@PathVariable Long id,
        @PathVariable String tableName) {
        return baseService.listColumns(id, tableName);
    }

    @Operation(summary = "查询表主键", description = "查询指定表的主键字段列表，用于 UPSERT 模式自动填充")
    @SaCheckPermission("etl:datasource:list")
    @GetMapping("/{id}/tables/{tableName}/primary-keys")
    public List<String> listPrimaryKeys(@PathVariable Long id, @PathVariable String tableName) {
        return baseService.listPrimaryKeys(id, tableName);
    }

    @Operation(summary = "解析 SQL 列名", description = "解析自定义查询 SQL 的列名列表，不拉取数据行，用于字段映射")
    @Parameter(name = "id", description = "数据源 ID", example = "1", in = ParameterIn.PATH)
    @SaCheckPermission("etl:datasource:list")
    @PostMapping("/{id}/sql-columns")
    public List<String> listSqlColumns(@PathVariable Long id, @RequestBody SqlExecuteReq req) {
        return baseService.listSqlColumns(id, req.getSql());
    }

    @Operation(summary = "执行查询 SQL", description = "对指定数据源执行 SELECT 查询，返回结果集")
    @Parameter(name = "id", description = "数据源 ID", example = "1", in = ParameterIn.PATH)
    @SaCheckPermission("etl:datasource:query")
    @PostMapping("/{id}/query")
    public SqlQueryResult executeQuery(@PathVariable Long id, @RequestBody SqlExecuteReq req) {
        return baseService.executeQuery(id, req.getSql());
    }

    @Operation(summary = "执行 DML/DDL SQL", description = "对指定数据源执行 DML/DDL 语句，支持多语句分号分隔")
    @Parameter(name = "id", description = "数据源 ID", example = "1", in = ParameterIn.PATH)
    @SaCheckPermission("etl:datasource:execute")
    @PostMapping("/{id}/execute-sql")
    public SqlExecuteResult executeSql(@PathVariable Long id, @RequestBody SqlExecuteReq req) {
        return baseService.executeSql(id, req.getSql(), req.isAllowDangerous());
    }
}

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

package top.continew.admin.goview.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import top.continew.admin.goview.model.query.GoviewDataSourceQuery;
import top.continew.admin.goview.model.req.GoviewDataSourceReq;
import top.continew.admin.goview.model.req.GoviewDataSourceTestReq;
import top.continew.admin.goview.model.req.GoviewDataSourceUpdateReq;
import top.continew.admin.goview.model.resp.GoviewDataSourceResp;
import top.continew.admin.goview.model.resp.GoviewTableColumnResp;
import top.continew.admin.goview.model.resp.GoviewTestConnectionResp;

import java.util.List;

/**
 * GoView 外部数据源业务接口
 *
 * <p>
 * 所有方法以租户 ID 隔离数据，查不到即按 404 处理；密码仅在服务端解密与加密存储，响应只回是否已配置。
 * </p>
 *
 * @author wyf
 * @since 5.0.0
 */
public interface GoviewDataSourceService {

    /**
     * 分页查询数据源。
     *
     * @param query    查询参数
     * @param tenantId 租户 ID
     * @return 分页结果
     */
    Page<GoviewDataSourceResp> page(GoviewDataSourceQuery query, Long tenantId);

    /**
     * 新增数据源。
     *
     * @param req      创建参数
     * @param tenantId 租户 ID
     * @param userId   操作人 ID
     * @return 数据源 ID
     */
    Long create(GoviewDataSourceReq req, Long tenantId, Long userId);

    /**
     * 修改数据源。
     *
     * @param req      修改参数
     * @param tenantId 租户 ID
     * @param userId   操作人 ID
     */
    void update(GoviewDataSourceUpdateReq req, Long tenantId, Long userId);

    /**
     * 删除数据源。
     *
     * @param id       数据源 ID
     * @param tenantId 租户 ID
     * @param userId   操作人 ID
     */
    void delete(Long id, Long tenantId, Long userId);

    /**
     * 测试未保存的数据源连接。
     *
     * @param req      测试参数
     * @param tenantId 租户 ID
     * @return 测试结果
     */
    GoviewTestConnectionResp testConnection(GoviewDataSourceTestReq req, Long tenantId);

    /**
     * 测试已保存的数据源连接。
     *
     * @param id       数据源 ID
     * @param tenantId 租户 ID
     * @return 测试结果
     */
    GoviewTestConnectionResp testConnection(Long id, Long tenantId);

    /**
     * 查询数据源表清单。
     *
     * @param id       数据源 ID
     * @param tenantId 租户 ID
     * @return 表名列表
     */
    List<String> listTables(Long id, Long tenantId);

    /**
     * 查询数据源表字段。
     *
     * @param id       数据源 ID
     * @param table    表名
     * @param tenantId 租户 ID
     * @return 字段列表
     */
    List<GoviewTableColumnResp> listColumns(Long id, String table, Long tenantId);
}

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
import top.continew.admin.goview.auth.GoviewPrincipal;
import top.continew.admin.goview.model.query.GoviewDatasetQuery;
import top.continew.admin.goview.model.req.GoviewDatasetReq;
import top.continew.admin.goview.model.req.GoviewDatasetUpdateReq;
import top.continew.admin.goview.model.resp.GoviewDatasetOptionResp;
import top.continew.admin.goview.model.resp.GoviewDatasetPreviewResp;
import top.continew.admin.goview.model.resp.GoviewDatasetResp;

import java.util.List;
import java.util.Map;

/**
 * GoView 数据集业务接口
 *
 * <p>
 * 数据集绑定同租户数据源，保存时完成 SQL 与参数静态校验；预览与运行时执行共用执行器。
 * </p>
 *
 * @author wyf
 * @since 5.0.0
 */
public interface GoviewDatasetService {

    /**
     * 分页查询数据集。
     *
     * @param query    查询参数
     * @param tenantId 租户 ID
     * @return 分页结果
     */
    Page<GoviewDatasetResp> page(GoviewDatasetQuery query, Long tenantId);

    /**
     * 新增数据集。
     *
     * @param req      创建参数
     * @param tenantId 租户 ID
     * @param userId   操作人 ID
     * @return 数据集 ID
     */
    Long create(GoviewDatasetReq req, Long tenantId, Long userId);

    /**
     * 修改数据集。
     *
     * @param req      修改参数
     * @param tenantId 租户 ID
     * @param userId   操作人 ID
     */
    void update(GoviewDatasetUpdateReq req, Long tenantId, Long userId);

    /**
     * 删除数据集。
     *
     * @param id       数据集 ID
     * @param tenantId 租户 ID
     * @param userId   操作人 ID
     */
    void delete(Long id, Long tenantId, Long userId);

    /**
     * 带参预览数据集。
     *
     * @param id       数据集 ID
     * @param params   扁平参数映射
     * @param tenantId 租户 ID
     * @return 预览结果
     */
    GoviewDatasetPreviewResp preview(Long id, Map<String, Object> params, Long tenantId);

    /**
     * 运行时按编码执行数据集。
     *
     * @param code      数据集编码
     * @param params    扁平参数映射
     * @param principal 调用主体
     * @return 数据行
     */
    List<Map<String, Object>> executeRuntime(String code, Map<String, Object> params,
        GoviewPrincipal principal);

    /**
     * 查询设计器数据集下拉选项。
     *
     * @param keyword   编码或名称关键词
     * @param limit     返回条数上限
     * @param principal 调用主体
     * @return 数据集选项
     */
    List<GoviewDatasetOptionResp> listOptions(String keyword, int limit,
        GoviewPrincipal principal);
}

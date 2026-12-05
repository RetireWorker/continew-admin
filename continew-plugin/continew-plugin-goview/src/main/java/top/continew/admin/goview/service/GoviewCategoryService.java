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

import top.continew.admin.goview.enums.GoviewCategoryBizTypeEnum;
import top.continew.admin.goview.model.req.GoviewCategoryCreateReq;
import top.continew.admin.goview.model.req.GoviewCategoryUpdateReq;
import top.continew.admin.goview.model.resp.GoviewCategoryNodeResp;

import java.util.List;

/**
 * GoView 报表与数据集分类业务接口
 *
 * <p>
 * 分类按租户与业务类型隔离；同级不允许重名，移动分类时校验不能成环，删除前校验空分类。
 * </p>
 *
 * @author wyf
 * @since 5.0.0
 */
public interface GoviewCategoryService {

    /**
     * 查询分类树。
     *
     * @param bizType  业务类型
     * @param tenantId 租户 ID
     * @return 分类树
     */
    List<GoviewCategoryNodeResp> tree(String bizType, Long tenantId);

    /**
     * 新增分类。
     *
     * @param req      创建参数
     * @param tenantId 租户 ID
     * @param userId   操作人 ID
     * @return 分类 ID
     */
    Long create(GoviewCategoryCreateReq req, Long tenantId, Long userId);

    /**
     * 修改分类，可同时移动到新的父分类。
     *
     * @param id       分类 ID
     * @param req      修改参数
     * @param tenantId 租户 ID
     * @param userId   操作人 ID
     */
    void update(Long id, GoviewCategoryUpdateReq req, Long tenantId, Long userId);

    /**
     * 删除分类。
     *
     * @param id       分类 ID
     * @param tenantId 租户 ID
     * @param userId   操作人 ID
     */
    void delete(Long id, Long tenantId, Long userId);

    /**
     * 校验对象要归属的分类，返回可落库的分类 ID。
     *
     * @param categoryId 分类 ID，{@code null} 或 {@code 0} 表示未分类
     * @param bizType    业务类型
     * @param tenantId   租户 ID
     * @return 分类 ID，未分类时为 {@code null}
     */
    Long resolveCategoryId(Long categoryId, GoviewCategoryBizTypeEnum bizType, Long tenantId);
}

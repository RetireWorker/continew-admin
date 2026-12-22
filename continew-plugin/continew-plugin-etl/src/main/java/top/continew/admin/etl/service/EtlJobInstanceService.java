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

import top.continew.admin.etl.enums.EtlInstanceStatusEnum;
import top.continew.admin.etl.model.entity.EtlJobInstanceDO;
import top.continew.admin.etl.model.query.EtlJobInstanceQuery;
import top.continew.admin.etl.model.req.EtlCallbackReq;
import top.continew.admin.etl.model.resp.EtlJobInstanceResp;
import top.continew.starter.extension.crud.model.query.PageQuery;
import top.continew.starter.extension.crud.model.resp.PageResp;

import java.util.List;

/**
 * ETL 任务实例业务接口
 *
 * @author continew
 * @since 2026/7/21
 */
public interface EtlJobInstanceService {

    /**
     * 分页查询实例
     *
     * @param query     查询条件
     * @param pageQuery 分页条件
     * @return 分页结果
     */
    PageResp<EtlJobInstanceResp> page(EtlJobInstanceQuery query, PageQuery pageQuery);

    /**
     * 查询实例详情
     *
     * @param id 实例 ID
     * @return 实例详情
     */
    EtlJobInstanceResp get(Long id);

    /**
     * 停止运行中的实例
     *
     * @param id 实例 ID
     * @return 实例详情
     */
    EtlJobInstanceResp stop(Long id);

    /**
     * 重跑历史实例
     *
     * @param id 实例 ID
     * @return 新实例详情
     */
    EtlJobInstanceResp rerun(Long id);

    /**
     * 根据 SeaTunnel 引擎回调更新实例状态和指标
     * <p>
     * 终态实例只接受同状态重复回调（幂等），未知状态、实例不存在或试图用回调覆盖终态时抛出业务异常。
     * </p>
     *
     * @param req 回调请求参数
     */
    void updateByCallback(EtlCallbackReq req);

    /**
     * 处理实例进入终态后的动作（运行期失败重跑判定 + 告警通知）
     *
     * <p>
     * 引擎回调与状态轮询均会更新实例终态，收敛到本方法统一处理：
     * 失败时先按任务配置登记自动重跑，已登记重跑则不告警（待重跑结果再判定）；
     * 无需重跑或重跑已耗尽时发送告警通知。
     * </p>
     *
     * @param instance       实例（status 已是新状态）
     * @param previousStatus 变更前的状态，用于避免重复回调导致的重复处理
     */
    void handleTerminalStatus(EtlJobInstanceDO instance, EtlInstanceStatusEnum previousStatus);

    /**
     * 批量删除实例历史（仅允许删除终态实例）
     *
     * @param ids 实例 ID 列表
     * @return 实际删除条数
     */
    int delete(List<Long> ids);

    /**
     * 按保留天数清理实例历史
     *
     * <p>
     * 清理创建时间早于「当前时间 - 保留天数」且已进入终态的实例，物理删除以释放存储。
     * </p>
     *
     * @param retentionDays 保留天数（为空时使用配置 continew.plugin.etl.cleanup.retention-days）
     * @return 实际清理条数
     */
    int cleanup(Integer retentionDays);
}

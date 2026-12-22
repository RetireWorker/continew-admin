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
import top.continew.admin.etl.enums.EtlTriggerTypeEnum;
import top.continew.admin.etl.model.entity.EtlJobDO;
import top.continew.admin.etl.model.entity.EtlJobVersionDO;
import top.continew.admin.etl.model.query.EtlJobQuery;
import top.continew.admin.etl.model.req.EtlJobPublishReq;
import top.continew.admin.etl.model.req.EtlJobReq;
import top.continew.admin.etl.model.req.EtlJobScheduleReq;
import top.continew.admin.etl.model.resp.EtlJobInstanceResp;
import top.continew.admin.etl.model.resp.EtlJobResp;
import top.continew.starter.data.service.IService;

import java.util.List;
import java.util.Map;

/**
 * ETL 任务业务接口
 *
 * @author continew
 * @since 2026/7/21
 */
public interface EtlJobService
    extends BaseService<EtlJobResp, EtlJobResp, EtlJobQuery, EtlJobReq>, IService<EtlJobDO> {

    /**
     * 发布任务配置
     *
     * @param id  任务 ID
     * @param req 发布请求
     * @return 任务响应
     */
    EtlJobResp publish(Long id, EtlJobPublishReq req);

    /**
     * 触发任务执行
     *
     * @param id          任务 ID
     * @param triggerType 触发方式
     * @return 实例响应
     */
    EtlJobInstanceResp trigger(Long id, EtlTriggerTypeEnum triggerType);

    /**
     * 触发任务执行（支持标记运行期自动重跑次数）
     *
     * <p>
     * 运行期自动重跑（T7）在创建新实例时需要把「已重跑次数」传递下去，
     * 用于后续判定重跑上限，因此提供带 runtimeRetryCount 的重载。
     * </p>
     *
     * <p>
     * 同一任务已有进行中实例（待提交/提交中/运行中/停止中）时拒绝本次触发，避免并行提交多个引擎作业。
     * </p>
     *
     * @param id                任务 ID
     * @param triggerType       触发方式
     * @param runtimeRetryCount 运行期已自动重跑次数（为空时视为 0）
     * @return 实例响应
     */
    EtlJobInstanceResp trigger(Long id, EtlTriggerTypeEnum triggerType, Integer runtimeRetryCount);

    /**
     * 启用定时调度
     *
     * @param id  任务 ID
     * @param req 调度参数
     * @return 任务响应
     */
    EtlJobResp enableSchedule(Long id, EtlJobScheduleReq req);

    /**
     * 停用定时调度
     *
     * @param id 任务 ID
     * @return 任务响应
     */
    EtlJobResp disableSchedule(Long id);

    /**
     * 查询版本列表
     *
     * @param id 任务 ID
     * @return 版本列表
     */
    List<Map<String, Object>> listVersions(Long id);

    /**
     * 停用任务（PUBLISHED -> DISABLED）
     *
     * @param id 任务 ID
     * @return 任务响应
     */
    EtlJobResp disable(Long id);

    /**
     * 启用任务（DISABLED -> PUBLISHED）
     *
     * @param id 任务 ID
     * @return 任务响应
     */
    EtlJobResp enable(Long id);

    /**
     * 复制任务
     *
     * <p>
     * 读取原任务配置，生成一个新的草稿任务：名称和编码追加 _copy 后缀，
     * 版本号重置为 0，清除发布配置、调度任务 ID 和引擎任务 ID。
     * </p>
     *
     * @param id 原任务 ID
     * @return 新任务 ID
     */
    Long copyJob(Long id);

    /**
     * 预览渲染后的配置（不保存）
     *
     * @param id 任务 ID
     * @return 渲染后的配置 JSON
     */
    Map<String, Object> previewRenderedConfig(Long id);

    /**
     * 基于表单数据实时预览渲染配置（不读 DB、不保存）
     *
     * @param req 任务表单数据
     * @return 渲染后的配置 JSON
     */
    Map<String, Object> previewRenderedConfigByForm(EtlJobReq req);

    /**
     * 导出任务配置
     *
     * @param id 任务 ID
     * @return 任务配置 JSON
     */
    Map<String, Object> exportJob(Long id);

    /**
     * 导入任务配置
     *
     * @param config 任务配置 JSON
     * @return 新任务 ID
     */
    Long importJob(Map<String, Object> config);

    /**
     * 查询版本详情（含配置快照和渲染后配置）
     *
     * @param jobId     任务 ID
     * @param versionId 版本记录 ID
     * @return 版本详情
     */
    EtlJobVersionDO getVersionDetail(Long jobId, Long versionId);

    /**
     * 回退到指定版本
     *
     * <p>
     * 将任务的任务配置和已发布配置恢复为指定版本快照的内容，版本号设为回退版本号， 任务状态置为已发布。回退后可基于该版本继续迭代发布新版本。
     * </p>
     *
     * @param jobId     任务 ID
     * @param versionId 版本记录 ID
     * @return 任务响应
     */
    EtlJobResp rollbackVersion(Long jobId, Long versionId);
}

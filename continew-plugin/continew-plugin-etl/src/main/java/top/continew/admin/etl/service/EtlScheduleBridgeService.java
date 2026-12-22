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

import top.continew.admin.etl.model.entity.EtlJobDO;
import top.continew.admin.etl.model.req.EtlJobScheduleReq;

/**
 * ETL 调度桥接业务接口
 *
 * @author continew
 * @since 2026/7/21
 */
public interface EtlScheduleBridgeService {

    /**
     * 创建或更新调度任务
     *
     * @param job 任务实体
     * @param req 调度参数
     * @return 调度任务 ID
     */
    Long createOrUpdate(EtlJobDO job, EtlJobScheduleReq req);

    /**
     * 禁用调度任务（不删除，只改状态为禁用）
     *
     * @param scheduleJobId 调度任务 ID
     */
    void disable(Long scheduleJobId);

    /**
     * 删除调度任务
     *
     * @param scheduleJobId 调度任务 ID
     */
    void delete(Long scheduleJobId);
}

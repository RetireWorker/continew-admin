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

package top.continew.admin.etl.model.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;
import top.continew.admin.common.base.model.entity.TenantBaseDO;
import top.continew.admin.etl.enums.EtlInstanceStatusEnum;
import top.continew.admin.etl.enums.EtlTriggerTypeEnum;

import java.io.Serial;
import java.time.LocalDateTime;

/**
 * ETL 任务实例实体
 *
 * @author continew
 * @since 2026/7/21
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("etl_job_instance")
public class EtlJobInstanceDO extends TenantBaseDO {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 任务 ID
     */
    private Long jobId;

    /**
     * 任务版本 ID
     */
    private Long jobVersionId;

    /**
     * 引擎任务 ID
     */
    private String engineJobId;

    /**
     * 触发方式
     */
    private EtlTriggerTypeEnum triggerType;

    /**
     * 平台实例状态
     */
    private EtlInstanceStatusEnum status;

    /**
     * 引擎原始状态
     */
    private String engineStatus;

    /**
     * 开始时间
     */
    private LocalDateTime startTime;

    /**
     * 结束时间
     */
    private LocalDateTime endTime;

    /**
     * 执行耗时（毫秒）
     */
    private Long durationMs;

    /**
     * 源读取条数
     */
    private Long sourceCount;

    /**
     * 目标写入条数
     */
    private Long sinkCount;

    /**
     * 指标 JSON
     */
    private String metricsJson;

    /**
     * 错误摘要
     */
    private String errorMessage;

    /**
     * 引擎原始响应 JSON
     */
    private String rawResponseJson;

    /**
     * 重试次数（提交到引擎阶段的失败重试次数）
     */
    private Integer retryCount;

    /**
     * 运行期自动重跑次数
     * <p>
     * 记录当前这条「重跑链路」上已经自动重跑过多少次，新实例继承上一实例的值 +1，
     * 达到任务配置的 retryCount 上限后停止重跑。
     * </p>
     */
    private Integer runtimeRetryCount;

    /**
     * 下次自动重跑时间
     * <p>
     * 运行失败且仍有重跑余量时写入（当前时间 + 任务配置的重跑间隔），
     * 定时扫描器到期后触发重跑并清空该值；为空表示无待重跑计划。
     * </p>
     */
    private LocalDateTime nextRetryTime;
}

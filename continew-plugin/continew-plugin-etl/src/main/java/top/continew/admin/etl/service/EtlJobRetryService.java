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

import top.continew.admin.etl.model.entity.EtlJobInstanceDO;

/**
 * ETL 运行期失败重跑业务接口
 *
 * <p>
 * 现有 {@code continew.plugin.etl.engine.max-retry} 只覆盖「提交到引擎」阶段的失败重试，
 * 作业提交成功后在引擎内运行失败既不重试也不重跑。本接口补齐运行期失败后的自动重跑：
 * 按任务配置（重跑次数 + 重跑间隔）登记待重跑实例，由定时扫描器到期后重新触发任务，
 * 重跑次数耗尽后再交由 {@link EtlAlertService} 告警。
 * </p>
 *
 * @author continew
 * @since 2026/9/14
 */
public interface EtlJobRetryService {

    /**
     * 实例运行期失败时登记自动重跑
     *
     * <p>
     * 任务未配置重跑策略、或本实例所在的重跑链路已达到次数上限时不登记。
     * 登记成功会写入 next_retry_time，由 {@link #scanAndRetry()} 到期后执行。
     * </p>
     *
     * @param instance 失败的实例（需包含 jobId、runtimeRetryCount）
     * @return true 表示已登记自动重跑（调用方此时不应再发送失败告警）
     */
    boolean scheduleRetry(EtlJobInstanceDO instance);

    /**
     * 扫描到期的待重跑实例并重新触发任务
     *
     * <p>
     * 由定时任务周期调用。为避免重复触发，取出后会先清空 next_retry_time 再执行重跑；
     * 重跑触发失败时直接发送失败告警，避免静默丢失。
     * </p>
     */
    void scanAndRetry();
}

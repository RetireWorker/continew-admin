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

package top.continew.admin.etl.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import top.continew.admin.etl.annotation.ConditionalOnEnabledEtl;
import top.continew.admin.etl.enums.EtlInstanceStatusEnum;
import top.continew.admin.etl.enums.EtlTriggerTypeEnum;
import top.continew.admin.etl.mapper.EtlJobInstanceMapper;
import top.continew.admin.etl.mapper.EtlJobMapper;
import top.continew.admin.etl.model.entity.EtlJobDO;
import top.continew.admin.etl.model.entity.EtlJobInstanceDO;
import top.continew.admin.etl.model.resp.EtlJobInstanceResp;
import top.continew.admin.etl.service.EtlAlertService;
import top.continew.admin.etl.service.EtlJobRetryService;
import top.continew.admin.etl.service.EtlJobService;
import top.continew.starter.extension.tenant.context.TenantContextHolder;

import java.time.LocalDateTime;
import java.util.List;

/**
 * ETL 运行期失败重跑业务实现
 *
 * <p>
 * 采用「登记 + 定时扫描」而非线程内 sleep，好处是重启后待重跑任务不丢失：
 * 实例运行失败后写入 next_retry_time，扫描器每 30 秒捞取到期任务重新触发，
 * 新实例继承 runtimeRetryCount + 1，达到任务配置的重跑上限后不再重跑，转而告警。
 * </p>
 *
 * @author continew
 * @since 2026/9/14
 */
@Slf4j
@Service
@RequiredArgsConstructor
@ConditionalOnEnabledEtl
public class EtlJobRetryServiceImpl implements EtlJobRetryService {

    /**
     * 重跑间隔下限（秒），避免配置过小导致失败任务被高频重跑冲击引擎
     */
    private static final int MIN_INTERVAL_SECONDS = 1;

    /**
     * 单次扫描最多处理的重跑实例数，避免一次性打出过多并发作业
     */
    private static final int SCAN_BATCH_SIZE = 20;

    private final EtlJobInstanceMapper instanceMapper;
    private final EtlJobMapper jobMapper;
    private final EtlJobService etlJobService;
    private final EtlAlertService alertService;

    @Override
    public boolean scheduleRetry(EtlJobInstanceDO instance) {
        try {
            EtlJobDO job = jobMapper.selectById(instance.getJobId());
            if (job == null) {
                return false;
            }
            int maxRetry = job.getRetryCount() == null ? 0 : job.getRetryCount();
            if (maxRetry <= 0) {
                // 未开启失败自动重跑，交由调用方直接告警
                return false;
            }
            int used =
                instance.getRuntimeRetryCount() == null ? 0 : instance.getRuntimeRetryCount();
            if (used >= maxRetry) {
                log.info("实例 {} 自动重跑次数已达上限（{}/{}），不再重跑", instance.getId(), used, maxRetry);
                return false;
            }
            int interval = job.getRetryIntervalSeconds() == null
                ? 60
                : job.getRetryIntervalSeconds();
            interval = Math.max(interval, MIN_INTERVAL_SECONDS);
            instance.setNextRetryTime(LocalDateTime.now().plusSeconds(interval));
            instanceMapper.updateById(instance);
            log.info("实例 {} 运行失败，已登记第 {} 次自动重跑，{} 秒后执行", instance.getId(), used + 1,
                interval);
            return true;
        } catch (Exception e) {
            log.error("登记实例 {} 自动重跑失败，将直接告警", instance.getId(), e);
            return false;
        }
    }

    @Override
    @Scheduled(fixedDelay = 30000)
    public void scanAndRetry() {
        // 后台定时任务没有租户上下文，忽略租户隔离避免拦截器报错
        TenantContextHolder.setIgnore(true);
        try {
            List<EtlJobInstanceDO> candidates = instanceMapper.selectList(
                Wrappers.lambdaQuery(EtlJobInstanceDO.class)
                    .eq(EtlJobInstanceDO::getStatus, EtlInstanceStatusEnum.FAILED)
                    .isNotNull(EtlJobInstanceDO::getNextRetryTime)
                    .le(EtlJobInstanceDO::getNextRetryTime, LocalDateTime.now())
                    .orderByAsc(EtlJobInstanceDO::getNextRetryTime)
                    .last("LIMIT " + SCAN_BATCH_SIZE));
            for (EtlJobInstanceDO instance : candidates) {
                retryInstance(instance);
            }
        } catch (Exception e) {
            log.error("扫描待重跑实例失败", e);
        } finally {
            TenantContextHolder.setIgnore(false);
        }
    }

    /**
     * 执行单个实例的自动重跑
     *
     * <p>
     * 先清空 next_retry_time 再触发，保证扫描到即「认领」该实例，避免下一轮重复触发；
     * 重跑触发失败（引擎不可达、任务已下线等）时直接发送失败告警。
     * </p>
     *
     * @param instance 待重跑实例
     */
    private void retryInstance(EtlJobInstanceDO instance) {
        try {
            instance.setNextRetryTime(null);
            instanceMapper.updateById(instance);
            int nextRetryCount =
                (instance.getRuntimeRetryCount() == null ? 0 : instance.getRuntimeRetryCount()) + 1;
            EtlJobInstanceResp resp =
                etlJobService.trigger(instance.getJobId(), EtlTriggerTypeEnum.RERUN,
                    nextRetryCount);
            log.info("实例 {} 运行期失败自动重跑：第 {} 次，新实例 {}", instance.getId(), nextRetryCount, resp
                .getId());
        } catch (Exception e) {
            log.error("实例 {} 自动重跑触发失败", instance.getId(), e);
            alertService.notifyInstanceFinished(instance, EtlInstanceStatusEnum.FAILED);
        }
    }
}

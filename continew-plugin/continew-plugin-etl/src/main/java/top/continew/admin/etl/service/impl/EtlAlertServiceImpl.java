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

import cn.hutool.core.util.StrUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import top.continew.admin.common.api.system.MessageApi;
import top.continew.admin.etl.annotation.ConditionalOnEnabledEtl;
import top.continew.admin.etl.config.EtlPluginProperties;
import top.continew.admin.etl.enums.EtlInstanceStatusEnum;
import top.continew.admin.etl.mapper.EtlJobMapper;
import top.continew.admin.etl.model.entity.EtlJobDO;
import top.continew.admin.etl.model.entity.EtlJobInstanceDO;
import top.continew.admin.etl.service.EtlAlertService;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * ETL 任务告警通知业务实现
 *
 * <p>
 * 复用系统消息能力（通过 continew-common 的 {@link MessageApi} 发送站内信，由 continew-system
 * 落库 sys_message 并经 WebSocket 实时推送），插件无需依赖 continew-system。
 * 接收人优先取配置 {@code continew.plugin.etl.alert.recipients}，未配置时回退到任务创建者。
 * 所有异常均在此层吞掉并记录日志，避免告警失败影响实例状态更新主流程。
 * </p>
 *
 * @author continew
 * @since 2026/9/14
 */
@Slf4j
@Service
@RequiredArgsConstructor
@ConditionalOnEnabledEtl
public class EtlAlertServiceImpl implements EtlAlertService {

    /**
     * 消息标题最大长度（与 sys_message.title 的 varchar(50) 对齐）
     */
    private static final int TITLE_MAX_LENGTH = 50;

    /**
     * 消息内容最大长度（超出截断，避免消息体过长影响阅读）
     */
    private static final int CONTENT_MAX_LENGTH = 500;

    /**
     * 消息点击后的跳转路径（运行实例页面）
     */
    private static final String INSTANCE_PAGE_PATH = "/etl/instance";

    private static final DateTimeFormatter TIME_FORMATTER =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final EtlJobMapper jobMapper;
    private final EtlPluginProperties properties;
    private final MessageApi messageApi;

    @Override
    public void notifyInstanceFinished(EtlJobInstanceDO instance, EtlInstanceStatusEnum status) {
        try {
            if (instance == null || status == null) {
                return;
            }
            EtlPluginProperties.Alert alert = properties.getAlert();
            if (alert == null || !alert.isEnabled()) {
                return;
            }
            boolean failed = status == EtlInstanceStatusEnum.FAILED;
            // 停止、取消属于用户主动行为，不打扰；STOPPED 例外：当前仅由停止超时兜底写入，需告警
            boolean success = status == EtlInstanceStatusEnum.SUCCESS;
            boolean stopTimeout = status == EtlInstanceStatusEnum.STOPPED;
            if (!failed && !success && !stopTimeout) {
                return;
            }
            // 成功通知默认关闭
            if (success && !alert.isSuccessNotification()) {
                return;
            }
            EtlJobDO job = jobMapper.selectById(instance.getJobId());
            if (job == null) {
                log.warn("发送 ETL 告警通知失败：任务 {} 不存在，instanceId={}", instance.getJobId(),
                    instance.getId());
                return;
            }
            List<String> recipients = resolveRecipients(job, alert);
            if (recipients.isEmpty()) {
                log.warn("ETL 任务 {} 实例 {} 无可用的告警接收人，跳过通知", job.getId(), instance.getId());
                return;
            }
            messageApi.send(StrUtil.sub(buildTitle(job, status), 0, TITLE_MAX_LENGTH), StrUtil.sub(
                buildContent(job, instance, status), 0, CONTENT_MAX_LENGTH), INSTANCE_PAGE_PATH,
                recipients);
            log.info("ETL 任务告警通知已发送：jobId={}, instanceId={}, status={}, recipients={}", job
                .getId(), instance.getId(), status.getValue(), recipients);
        } catch (Exception e) {
            // 告警属于旁路能力，任何异常都不能影响实例状态写入与重跑判定
            log.error("发送 ETL 任务告警通知异常：instanceId={}", instance.getId(), e);
        }
    }

    /**
     * 解析告警接收人
     *
     * <p>
     * 配置了 recipients 时按逗号拆分并去重，否则回退到任务创建者。
     * </p>
     *
     * @param job   任务实体
     * @param alert 告警配置
     * @return 接收人用户 ID 列表（字符串形式），可能为空
     */
    private List<String> resolveRecipients(EtlJobDO job, EtlPluginProperties.Alert alert) {
        List<String> recipients = new ArrayList<>();
        if (StrUtil.isNotBlank(alert.getRecipients())) {
            for (String item : alert.getRecipients().split(",")) {
                String userId = StrUtil.trimToEmpty(item);
                if (StrUtil.isNotBlank(userId) && !recipients.contains(userId)) {
                    recipients.add(userId);
                }
            }
        }
        if (recipients.isEmpty() && job.getCreateUser() != null) {
            recipients.add(String.valueOf(job.getCreateUser()));
        }
        return recipients;
    }

    /**
     * 构建消息标题
     *
     * @param job    任务实体
     * @param status 终态状态
     * @return 消息标题
     */
    private String buildTitle(EtlJobDO job, EtlInstanceStatusEnum status) {
        String result = status == EtlInstanceStatusEnum.SUCCESS
            ? "执行成功"
            : (status == EtlInstanceStatusEnum.STOPPED ? "停止超时" : "执行失败");
        return "ETL任务" + result + " - "
            + StrUtil.blankToDefault(job.getJobName(), job.getJobCode());
    }

    /**
     * 构建消息内容
     *
     * @param job      任务实体
     * @param instance 实例
     * @param status   终态状态
     * @return 消息内容
     */
    private String buildContent(EtlJobDO job, EtlJobInstanceDO instance,
        EtlInstanceStatusEnum status) {
        StringBuilder sb = new StringBuilder();
        sb.append("任务【").append(StrUtil.blankToDefault(job.getJobName(), "-")).append("】");
        if (status == EtlInstanceStatusEnum.SUCCESS) {
            sb.append("执行成功。");
        } else if (status == EtlInstanceStatusEnum.STOPPED) {
            sb.append("停止超时，已置为已停止，请检查引擎侧作业是否仍在运行。");
        } else {
            sb.append("执行失败。");
            int runtimeRetryCount =
                instance.getRuntimeRetryCount() == null ? 0 : instance.getRuntimeRetryCount();
            if (runtimeRetryCount > 0) {
                sb.append("已自动重跑 ").append(runtimeRetryCount).append(" 次仍未成功，请及时排查。");
            }
        }
        sb.append("\n任务编码：").append(StrUtil.blankToDefault(job.getJobCode(), "-"));
        sb.append("\n实例 ID：").append(instance.getId());
        if (StrUtil.isNotBlank(instance.getEngineJobId())) {
            sb.append("\n引擎任务 ID：").append(instance.getEngineJobId());
        }
        sb.append("\n触发方式：").append(instance.getTriggerType() == null ? "-" : instance
            .getTriggerType()
            .getDescription());
        if (instance.getStartTime() != null) {
            sb.append("\n开始时间：").append(instance.getStartTime().format(TIME_FORMATTER));
        }
        if (instance.getEndTime() != null) {
            sb.append("\n结束时间：").append(instance.getEndTime().format(TIME_FORMATTER));
        }
        if (instance.getDurationMs() != null) {
            sb.append("\n执行耗时：").append(instance.getDurationMs()).append(" 毫秒");
        }
        if (StrUtil.isNotBlank(instance.getErrorMessage())) {
            sb.append("\n错误信息：").append(instance.getErrorMessage());
        }
        return sb.toString();
    }
}

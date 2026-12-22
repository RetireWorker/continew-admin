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

/**
 * ETL 任务告警通知业务接口
 *
 * <p>
 * 任务实例进入终态时，通过系统消息（sys_message + WebSocket）通知任务创建者或配置的接收人，
 * 解决任务失败后「零通知、只能靠人盯列表」的运维盲区。
 * </p>
 *
 * @author continew
 * @since 2026/9/14
 */
public interface EtlAlertService {

    /**
     * 发送实例终态告警通知
     *
     * <p>
     * 通知行为受 {@code continew.plugin.etl.alert} 配置控制：
     * 关闭告警或终态为成功且未开启成功通知时直接跳过。通知发送失败仅记录日志，不影响调用方主流程。
     * </p>
     *
     * @param instance 实例（需包含 jobId、status、errorMessage 等字段）
     * @param status   实例终态状态
     */
    void notifyInstanceFinished(EtlJobInstanceDO instance, EtlInstanceStatusEnum status);
}

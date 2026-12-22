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

package top.continew.admin.common.api.system;

import java.util.List;

/**
 * 消息业务 API
 *
 * <p>供插件模块跨模块发送站内信，避免直接依赖 {@code continew-system} 的 Service 实现。</p>
 *
 * @author wyf
 * @since 5.0.0
 */
public interface MessageApi {

    /**
     * 发送站内信
     *
     * @param title   标题
     * @param content 内容
     * @param userIds 接收人用户 ID 列表（字符串形式），为空表示发送给所有用户
     */
    void send(String title, String content, List<String> userIds);

    /**
     * 发送站内信（可指定点击后的跳转路径）
     *
     * @param title   标题
     * @param content 内容
     * @param path    跳转路径（如 /etl/instance），为空表示不可跳转
     * @param userIds 接收人用户 ID 列表（字符串形式），为空表示发送给所有用户
     */
    void send(String title, String content, String path, List<String> userIds);
}

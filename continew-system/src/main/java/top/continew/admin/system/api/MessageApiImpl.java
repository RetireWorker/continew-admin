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

package top.continew.admin.system.api;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import top.continew.admin.common.api.system.MessageApi;
import top.continew.admin.system.enums.MessageTypeEnum;
import top.continew.admin.system.model.req.MessageReq;
import top.continew.admin.system.service.MessageService;

import java.util.List;

/**
 * 消息业务 API 实现
 *
 * @author wyf
 * @since 5.0.0
 */
@Service
@RequiredArgsConstructor
public class MessageApiImpl implements MessageApi {

    private final MessageService messageService;

    @Override
    public void send(String title, String content, List<String> userIds) {
        send(title, content, null, userIds);
    }

    @Override
    public void send(String title, String content, String path, List<String> userIds) {
        MessageReq req = new MessageReq(MessageTypeEnum.SYSTEM);
        req.setTitle(title);
        req.setContent(content);
        req.setPath(path);
        messageService.add(req, userIds);
    }
}

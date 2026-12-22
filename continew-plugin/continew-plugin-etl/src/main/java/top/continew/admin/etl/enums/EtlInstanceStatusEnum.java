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

package top.continew.admin.etl.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import top.continew.starter.core.enums.BaseEnum;

/**
 * ETL 实例状态枚举
 *
 * @author continew
 * @since 2026/7/21
 */
@Getter
@RequiredArgsConstructor
public enum EtlInstanceStatusEnum implements BaseEnum<String> {

    PENDING_SUBMIT("PENDING_SUBMIT", "待提交"),
    SUBMITTING("SUBMITTING", "提交中"),
    RUNNING("RUNNING", "运行中"),
    SUCCESS("SUCCESS", "成功"),
    FAILED("FAILED", "失败"),
    STOPPING("STOPPING", "停止中"),
    STOPPED("STOPPED", "已停止"),
    CANCELED("CANCELED", "已取消");

    private final String value;
    private final String description;
}

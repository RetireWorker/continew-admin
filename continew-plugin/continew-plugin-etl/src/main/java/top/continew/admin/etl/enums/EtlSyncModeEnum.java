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
 * ETL 同步模式枚举（纯读取方式，与写入方式 writeMode 解耦）
 *
 * <p>定义数据从源端读取的方式。</p>
 * <p>CDC 模式不再作为同步模式选项，由源连接器类型（-CDC 后缀）自动推断。</p>
 *
 * @author continew
 * @since 2026/7/22
 */
@Getter
@RequiredArgsConstructor
public enum EtlSyncModeEnum implements BaseEnum<String> {

    FULL("FULL", "全量同步"), INCREMENTAL("INCREMENTAL", "增量同步"), CUSTOM_SQL("CUSTOM_SQL", "自定义SQL");

    private final String value;
    private final String description;
}

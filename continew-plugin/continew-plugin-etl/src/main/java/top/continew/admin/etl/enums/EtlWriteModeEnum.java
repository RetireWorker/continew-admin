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
 * ETL 写入方式枚举
 *
 * <p>定义数据写入目标端的方式，与读取方式（syncMode）解耦。</p>
 *
 * @author continew
 * @since 2026/7/31
 */
@Getter
@RequiredArgsConstructor
public enum EtlWriteModeEnum implements BaseEnum<String> {

    INSERT("INSERT", "追加"), UPSERT("UPSERT", "更新或插入"), TRUNCATE_INSERT("TRUNCATE_INSERT", "清空后插入");

    private final String value;
    private final String description;
}

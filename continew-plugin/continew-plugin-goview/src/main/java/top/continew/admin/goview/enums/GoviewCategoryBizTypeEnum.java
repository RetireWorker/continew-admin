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

package top.continew.admin.goview.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import top.continew.admin.goview.exception.GoviewException;
import top.continew.starter.core.enums.BaseEnum;

/**
 * GoView 分类业务类型
 *
 * @author wyf
 * @since 5.0.0
 */
@Getter
@RequiredArgsConstructor
public enum GoviewCategoryBizTypeEnum implements BaseEnum<String> {

    /**
     * 报表分类
     */
    REPORT("report", "报表", "report:goview:list"),

    /**
     * 数据集分类
     */
    DATASET("dataset", "数据集", "report:goview:dataset:list");

    private final String value;
    private final String description;
    /**
     * 读取该分类树所需的页面列表权限
     */
    private final String listPermission;

    /**
     * 根据值取枚举，值不合法时抛出参数错误。
     *
     * @param value 业务类型
     * @return 枚举
     */
    public static GoviewCategoryBizTypeEnum ofOrThrow(String value) {
        for (GoviewCategoryBizTypeEnum type : values()) {
            if (type.value.equals(value)) {
                return type;
            }
        }
        throw GoviewException.of(400, "分类类型不合法");
    }
}

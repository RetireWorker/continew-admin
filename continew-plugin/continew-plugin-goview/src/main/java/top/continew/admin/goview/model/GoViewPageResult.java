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

package top.continew.admin.goview.model;

import com.baomidou.mybatisplus.core.metadata.IPage;
import lombok.Getter;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * GoView 运行时分页响应信封
 *
 * <p>
 * GoView 要求 {@code count} 与 {@code data} 平级，不嵌套在 {@code data} 内。
 * </p>
 *
 * @param <T> 数据类型
 * @author wyf
 * @since 5.0.0
 */
@Getter
public class GoViewPageResult<T> implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private final int code;
    private final String message;
    private final long count;
    private final List<T> data;

    private GoViewPageResult(int code, String message, long count, List<T> data) {
        this.code = code;
        this.message = message;
        this.count = count;
        this.data = data;
    }

    /**
     * 创建成功响应。
     *
     * @param page 分页结果
     * @param <T>  数据类型
     * @return 成功响应
     */
    public static <T> GoViewPageResult<T> ok(IPage<T> page) {
        return new GoViewPageResult<>(GoViewResult.SUCCESS, "", page.getTotal(), page.getRecords());
    }
}

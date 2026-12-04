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

package top.continew.admin.goview.model.resp;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;
import java.util.Map;

/**
 * GoView 数据集预览响应
 *
 * @author wyf
 * @since 5.0.0
 */
@Data
@Builder
@Schema(description = "GoView 数据集预览响应")
public class GoviewDatasetPreviewResp implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 列元信息
     */
    @Schema(description = "列元信息")
    private List<Column> columns;

    /**
     * 数据行
     */
    @Schema(description = "数据行")
    private List<Map<String, Object>> rows;

    /**
     * 是否达到行数上限
     */
    @Schema(description = "是否达到行数上限")
    private Boolean truncated;

    /**
     * 列元信息
     *
     * @param name 列名
     * @param type 列类型
     */
    @Schema(description = "列元信息")
    public record Column(String name, String type) implements Serializable {

        @Serial
        private static final long serialVersionUID = 1L;
    }
}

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
import lombok.Data;
import top.continew.admin.goview.model.req.GoviewDatasetParamReq;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * GoView 数据集选项响应参数
 *
 * <p>
 * 仅暴露设计器下拉所需的编码、名称、行数上限与参数定义，不含 SQL 与数据源实现细节。
 * </p>
 *
 * @author wyf
 * @since 5.0.0
 */
@Data
@Schema(description = "GoView 数据集选项响应参数")
public class GoviewDatasetOptionResp implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 数据集编码
     */
    @Schema(description = "数据集编码")
    private String code;

    /**
     * 数据集名称
     */
    @Schema(description = "数据集名称")
    private String name;

    /**
     * 返回行数上限
     */
    @Schema(description = "返回行数上限")
    private Integer maxRows;

    /**
     * 参数定义
     */
    @Schema(description = "参数定义")
    private List<GoviewDatasetParamReq> params;
}

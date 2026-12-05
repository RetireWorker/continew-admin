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
import top.continew.admin.common.enums.DisEnableStatusEnum;
import top.continew.admin.goview.model.req.GoviewDatasetParamReq;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.List;

/**
 * GoView 数据集响应
 *
 * @author wyf
 * @since 5.0.0
 */
@Data
@Schema(description = "GoView 数据集响应")
public class GoviewDatasetResp implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * ID
     */
    @Schema(description = "ID")
    private Long id;

    /**
     * 分类 ID（空：未分类）
     */
    @Schema(description = "分类 ID（空：未分类）")
    private String categoryId;

    /**
     * 数据源 ID
     */
    @Schema(description = "数据源 ID")
    private Long datasourceId;

    /**
     * 唯一编码
     */
    @Schema(description = "唯一编码")
    private String code;

    /**
     * 名称
     */
    @Schema(description = "名称")
    private String name;

    /**
     * 只读 SELECT
     */
    @Schema(description = "只读 SELECT")
    private String sqlText;

    /**
     * 参数定义
     */
    @Schema(description = "参数定义")
    private List<GoviewDatasetParamReq> params;

    /**
     * 返回行数上限
     */
    @Schema(description = "返回行数上限")
    private Integer maxRows;

    /**
     * 结果缓存秒数
     */
    @Schema(description = "结果缓存秒数")
    private Integer cacheSeconds;

    /**
     * 状态
     */
    @Schema(description = "状态")
    private DisEnableStatusEnum status;

    /**
     * 备注
     */
    @Schema(description = "备注")
    private String remarks;

    /**
     * 创建时间
     */
    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    /**
     * 修改时间
     */
    @Schema(description = "修改时间")
    private LocalDateTime updateTime;
}

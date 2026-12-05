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

import java.io.Serial;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * GoView 分类树节点响应
 *
 * <p>
 * ID 以字符串返回，避免前端解析雪花 ID 时丢失精度。
 * </p>
 *
 * @author wyf
 * @since 5.0.0
 */
@Data
@Schema(description = "GoView 分类树节点响应")
public class GoviewCategoryNodeResp implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "分类 ID")
    private String id;

    @Schema(description = "业务类型（report：报表；dataset：数据集）")
    private String bizType;

    @Schema(description = "父分类 ID（0：根分类）")
    private String parentId;

    @Schema(description = "分类名称")
    private String name;

    @Schema(description = "排序")
    private Integer sort;

    @Schema(description = "子分类")
    private List<GoviewCategoryNodeResp> children = new ArrayList<>();
}

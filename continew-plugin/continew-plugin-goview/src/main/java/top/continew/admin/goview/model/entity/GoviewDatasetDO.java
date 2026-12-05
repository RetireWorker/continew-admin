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

package top.continew.admin.goview.model.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import top.continew.admin.common.base.model.entity.TenantBaseDO;
import top.continew.admin.common.enums.DisEnableStatusEnum;

import java.io.Serial;

/**
 * GoView 数据集实体
 *
 * @author wyf
 * @since 5.0.0
 */
@Data
@TableName("goview_dataset")
public class GoviewDatasetDO extends TenantBaseDO {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 分类 ID（空：未分类）
     */
    private Long categoryId;

    /**
     * 数据源 ID
     */
    private Long datasourceId;

    /**
     * 唯一编码
     */
    private String code;

    /**
     * 名称
     */
    private String name;

    /**
     * 只读 SELECT
     */
    private String sqlText;

    /**
     * 参数定义 JSON
     */
    private String paramsJson;

    /**
     * 返回行数上限
     */
    private Integer maxRows;

    /**
     * 结果缓存秒数
     */
    private Integer cacheSeconds;

    /**
     * 状态
     */
    private DisEnableStatusEnum status;

    /**
     * 备注
     */
    private String remarks;
}

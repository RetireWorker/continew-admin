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

package top.continew.admin.etl.model.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;
import top.continew.admin.common.base.model.entity.TenantBaseDO;
import top.continew.admin.common.enums.DisEnableStatusEnum;

import java.io.Serial;

/**
 * ETL 配置模板实体
 *
 * @author continew
 * @since 2026/7/22
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("etl_config_template")
public class EtlConfigTemplateDO extends TenantBaseDO {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 模板名称
     */
    private String name;

    /**
     * 模板编码
     */
    private String code;

    /**
     * 源连接器类型
     */
    private String sourceType;

    /**
     * 目标连接器类型
     */
    private String sinkType;

    /**
     * 同步模式（FULL/INCREMENTAL/CDC/CUSTOM_SQL），为空表示通用
     */
    private String syncMode;

    /**
     * 模板描述
     */
    private String description;

    /**
     * 模板配置 JSON（含 ${} 占位符）
     */
    private String configJson;

    /**
     * 占位符说明 JSON
     */
    private String placeholders;

    /**
     * 排序
     */
    private Integer sort;

    /**
     * 状态
     */
    private DisEnableStatusEnum status;
}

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
import top.continew.admin.common.base.model.entity.BaseDO;

import java.io.Serial;

/**
 * ETL SQL 执行历史实体
 *
 * @author continew
 * @since 2026/7/24
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("etl_sql_history")
public class EtlSqlHistoryDO extends BaseDO {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 数据源 ID
     */
    private Long datasourceId;

    /**
     * 数据源名称（冗余）
     */
    private String datasourceName;

    /**
     * SQL 内容
     */
    private String sqlContent;

    /**
     * SQL 类型
     */
    private String sqlType;

    /**
     * 执行状态（1：成功；2：失败）
     */
    private Integer status;

    /**
     * 影响行数
     */
    private Integer affectedRows;

    /**
     * 错误信息
     */
    private String errorMessage;

    /**
     * 执行耗时（毫秒）
     */
    private Long costMs;
}

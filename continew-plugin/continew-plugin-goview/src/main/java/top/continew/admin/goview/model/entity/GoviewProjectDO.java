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
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Data;
import top.continew.admin.common.base.model.entity.TenantBaseDO;

import java.io.Serial;

/**
 * GoView 大屏项目实体类
 *
 * @author wyf
 * @since 5.0.0
 */
@Data
@TableName("goview_project")
public class GoviewProjectDO extends TenantBaseDO {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 分类 ID（空：未分类）
     */
    private Long categoryId;

    /**
     * 项目名称
     */
    private String projectName;

    /**
     * 发布状态（-1：未发布；1：已发布）
     */
    private Integer state;

    /**
     * 缩略图地址
     */
    private String indexImage;

    /**
     * 备注
     */
    private String remarks;

    /**
     * 草稿内容
     */
    private String draftContent;

    /**
     * 已发布快照
     */
    private String publishedContent;

    /**
     * 发布版本号
     */
    private Integer publishedVersion;

    /**
     * 乐观锁版本
     */
    @Version
    private Integer version;
}

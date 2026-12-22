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

package top.continew.admin.etl.mapper;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import top.continew.admin.etl.model.entity.EtlJobDO;
import top.continew.starter.data.mapper.BaseMapper;

/**
 * ETL 任务 Mapper
 *
 * @author continew
 * @since 2026/7/21
 */
public interface EtlJobMapper extends BaseMapper<EtlJobDO> {

    /**
     * 对任务行加排他锁
     * <p>
     * 用于触发任务前的并发去重：事务内先锁定任务行，再检查并创建实例，
     * 使同一任务的多个触发入口串行化。必须在事务中调用，否则锁随语句结束释放。
     * </p>
     *
     * @param id 任务 ID
     * @return 任务 ID，任务不存在或已删除时返回 null
     */
    @Select("SELECT id FROM etl_job WHERE id = #{id} AND deleted = 0 FOR UPDATE")
    Long lockById(@Param("id") Long id);
}

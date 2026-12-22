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

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Param;
import top.continew.admin.etl.model.entity.EtlJobInstanceDO;
import top.continew.starter.data.mapper.BaseMapper;

import java.time.LocalDateTime;
import java.util.Collection;

/**
 * ETL 任务实例 Mapper
 *
 * <p>
 * 实例历史清理需要真正释放存储空间，而框架默认开启逻辑删除（deleted = id），
 * 因此这里提供物理删除语句。为避免误删运行中实例，删除条件中强制限定终态状态。
 * </p>
 *
 * @author continew
 * @since 2026/7/21
 */
public interface EtlJobInstanceMapper extends BaseMapper<EtlJobInstanceDO> {

    /**
     * 物理删除指定 ID 的终态实例
     *
     * @param ids      实例 ID 集合
     * @param statuses 允许删除的实例状态（枚举值集合）
     * @return 实际删除行数
     */
    @Delete("<script>DELETE FROM etl_job_instance WHERE id IN "
        + "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach> "
        + "AND status IN "
        + "<foreach collection='statuses' item='status' open='(' separator=',' close=')'>#{status}</foreach></script>")
    int physicalDeleteByIds(@Param("ids") Collection<Long> ids,
        @Param("statuses") Collection<String> statuses);

    /**
     * 物理清理指定时间之前创建的终态实例
     *
     * @param statuses 允许删除的实例状态（枚举值集合）
     * @param before   时间分界（创建时间早于该时间的实例将被清理）
     * @return 实际删除行数
     */
    @Delete("<script>DELETE FROM etl_job_instance WHERE status IN "
        + "<foreach collection='statuses' item='status' open='(' separator=',' close=')'>#{status}</foreach> "
        + "AND create_time &lt; #{before}</script>")
    int physicalDeleteTerminalBefore(@Param("statuses") Collection<String> statuses,
        @Param("before") LocalDateTime before);
}

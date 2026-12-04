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

package top.continew.admin.goview.mapper;

import com.baomidou.mybatisplus.core.metadata.IPage;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import top.continew.admin.goview.model.entity.GoviewDataSourceDO;
import top.continew.starter.data.mapper.BaseMapper;

import java.time.LocalDateTime;

/**
 * GoView 外部数据源 Mapper
 *
 * <p>
 * 语句显式携带租户与 {@code deleted = 0} 条件，不依赖租户插件与逻辑删除的自动拼接。
 * </p>
 *
 * @author wyf
 * @since 5.0.0
 */
@Mapper
public interface GoviewDataSourceMapper extends BaseMapper<GoviewDataSourceDO> {

    /**
     * 分页查询数据源。
     *
     * @param page     分页参数
     * @param tenantId 租户 ID
     * @param keywords 名称或编码关键词
     * @return 分页结果
     */
    @Select("""
        <script>
        SELECT id, tenant_id, name, code, db_type, jdbc_url, username, password, pool_size,
               query_timeout, status, remarks, create_user, create_time, update_user, update_time
        FROM goview_datasource
        WHERE tenant_id = #{tenantId} AND deleted = 0
        <if test="keywords != null and keywords != ''">
            AND (name LIKE CONCAT('%', #{keywords}, '%') OR code LIKE CONCAT('%', #{keywords}, '%'))
        </if>
        ORDER BY update_time DESC, id DESC
        </script>
        """)
    IPage<GoviewDataSourceDO> selectDataSourcePage(IPage<GoviewDataSourceDO> page,
        @Param("tenantId") Long tenantId,
        @Param("keywords") String keywords);

    /**
     * 根据 ID 查询数据源。
     *
     * @param id       数据源 ID
     * @param tenantId 租户 ID
     * @return 数据源，不存在时返回 {@code null}
     */
    @Select("""
        SELECT id, tenant_id, name, code, db_type, jdbc_url, username, password, pool_size,
               query_timeout, status, remarks, create_user, create_time, update_user, update_time
        FROM goview_datasource
        WHERE id = #{id} AND tenant_id = #{tenantId} AND deleted = 0
        """)
    GoviewDataSourceDO selectByIdAndTenant(@Param("id") Long id,
        @Param("tenantId") Long tenantId);

    /**
     * 统计同租户下的编码数量。
     *
     * @param tenantId  租户 ID
     * @param code      编码
     * @param excludeId 排除的 ID，为 {@code null} 时不排除
     * @return 数量
     */
    @Select("""
        <script>
        SELECT COUNT(1)
        FROM goview_datasource
        WHERE tenant_id = #{tenantId} AND code = #{code} AND deleted = 0
        <if test="excludeId != null">
            AND id != #{excludeId}
        </if>
        </script>
        """)
    long countByCode(@Param("tenantId") Long tenantId, @Param("code") String code,
        @Param("excludeId") Long excludeId);

    /**
     * 逻辑删除数据源。
     *
     * @param id         数据源 ID
     * @param tenantId   租户 ID
     * @param userId     操作用户 ID
     * @param updateTime 删除时间
     * @return 影响行数
     */
    @Update("""
        UPDATE goview_datasource
        SET deleted = id, update_user = #{userId}, update_time = #{updateTime}
        WHERE id = #{id} AND tenant_id = #{tenantId} AND deleted = 0
        """)
    int markDeleted(@Param("id") Long id, @Param("tenantId") Long tenantId,
        @Param("userId") Long userId, @Param("updateTime") LocalDateTime updateTime);
}

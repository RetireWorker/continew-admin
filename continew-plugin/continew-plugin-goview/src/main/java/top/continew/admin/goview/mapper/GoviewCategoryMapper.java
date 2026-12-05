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

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import top.continew.admin.goview.model.entity.GoviewCategoryDO;
import top.continew.starter.data.mapper.BaseMapper;

import java.time.LocalDateTime;
import java.util.List;

/**
 * GoView 报表与数据集分类 Mapper
 *
 * <p>
 * 语句显式携带租户与 {@code deleted = 0} 条件，不依赖租户插件与逻辑删除的自动拼接。
 * </p>
 *
 * @author wyf
 * @since 5.0.0
 */
@Mapper
public interface GoviewCategoryMapper extends BaseMapper<GoviewCategoryDO> {

    /**
     * 查询指定业务类型的全部分类。
     *
     * @param tenantId 租户 ID
     * @param bizType  业务类型
     * @return 分类列表
     */
    @Select("""
        SELECT id, tenant_id, biz_type, parent_id, name, sort, create_user, create_time,
               update_user, update_time
        FROM goview_category
        WHERE tenant_id = #{tenantId} AND biz_type = #{bizType} AND deleted = 0
        ORDER BY sort ASC, id ASC
        """)
    List<GoviewCategoryDO> selectByBizType(@Param("tenantId") Long tenantId,
        @Param("bizType") String bizType);

    /**
     * 根据 ID 查询分类。
     *
     * @param id       分类 ID
     * @param tenantId 租户 ID
     * @return 分类，不存在时返回 {@code null}
     */
    @Select("""
        SELECT id, tenant_id, biz_type, parent_id, name, sort, create_user, create_time,
               update_user, update_time
        FROM goview_category
        WHERE id = #{id} AND tenant_id = #{tenantId} AND deleted = 0
        """)
    GoviewCategoryDO selectByIdAndTenant(@Param("id") Long id,
        @Param("tenantId") Long tenantId);

    /**
     * 统计同级同类型的重名分类数量。
     *
     * @param tenantId  租户 ID
     * @param bizType   业务类型
     * @param parentId  父分类 ID
     * @param name      分类名称
     * @param excludeId 排除的分类 ID，为 {@code null} 时不排除
     * @return 数量
     */
    @Select("""
        <script>
        SELECT COUNT(1)
        FROM goview_category
        WHERE tenant_id = #{tenantId} AND biz_type = #{bizType} AND parent_id = #{parentId}
          AND name = #{name} AND deleted = 0
        <if test="excludeId != null">
            AND id != #{excludeId}
        </if>
        </script>
        """)
    long countByName(@Param("tenantId") Long tenantId, @Param("bizType") String bizType,
        @Param("parentId") Long parentId, @Param("name") String name,
        @Param("excludeId") Long excludeId);

    /**
     * 统计直接子分类数量。
     *
     * @param tenantId 租户 ID
     * @param parentId 父分类 ID
     * @return 数量
     */
    @Select("""
        SELECT COUNT(1)
        FROM goview_category
        WHERE tenant_id = #{tenantId} AND parent_id = #{parentId} AND deleted = 0
        """)
    long countByParent(@Param("tenantId") Long tenantId, @Param("parentId") Long parentId);

    /**
     * 修改分类名称、父分类与排序。
     *
     * @param id         分类 ID
     * @param tenantId   租户 ID
     * @param parentId   父分类 ID
     * @param name       分类名称
     * @param sort       排序
     * @param userId     操作用户 ID
     * @param updateTime 修改时间
     * @return 影响行数
     */
    @Update("""
        UPDATE goview_category
        SET parent_id = #{parentId}, name = #{name}, sort = #{sort},
            update_user = #{userId}, update_time = #{updateTime}
        WHERE id = #{id} AND tenant_id = #{tenantId} AND deleted = 0
        """)
    int updateInfo(@Param("id") Long id, @Param("tenantId") Long tenantId,
        @Param("parentId") Long parentId, @Param("name") String name,
        @Param("sort") Integer sort, @Param("userId") Long userId,
        @Param("updateTime") LocalDateTime updateTime);

    /**
     * 逻辑删除分类。
     *
     * @param id         分类 ID
     * @param tenantId   租户 ID
     * @param userId     操作用户 ID
     * @param updateTime 删除时间
     * @return 影响行数
     */
    @Update("""
        UPDATE goview_category
        SET deleted = id, update_user = #{userId}, update_time = #{updateTime}
        WHERE id = #{id} AND tenant_id = #{tenantId} AND deleted = 0
        """)
    int markDeleted(@Param("id") Long id, @Param("tenantId") Long tenantId,
        @Param("userId") Long userId, @Param("updateTime") LocalDateTime updateTime);
}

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
import top.continew.admin.goview.model.entity.GoviewDatasetDO;
import top.continew.starter.data.mapper.BaseMapper;

import java.time.LocalDateTime;
import java.util.List;

/**
 * GoView 数据集 Mapper
 *
 * <p>
 * 语句显式携带租户与 {@code deleted = 0} 条件，不依赖租户插件与逻辑删除的自动拼接。
 * </p>
 *
 * @author wyf
 * @since 5.0.0
 */
@Mapper
public interface GoviewDatasetMapper extends BaseMapper<GoviewDatasetDO> {

    /**
     * 分页查询数据集。
     *
     * @param page         分页参数
     * @param tenantId     租户 ID
     * @param keywords     名称、编码或 SQL 关键词
     * @param datasourceId 数据源 ID，为 {@code null} 时不筛选
     * @param categoryId   分类 ID（0：未分类；为空：不过滤）
     * @return 分页结果
     */
    @Select("""
        <script>
        SELECT id, tenant_id, category_id, datasource_id, code, name, sql_text, params_json,
               max_rows, cache_seconds, status, remarks, create_user, create_time, update_user,
               update_time
        FROM goview_dataset
        WHERE tenant_id = #{tenantId} AND deleted = 0
        <if test="keywords != null and keywords != ''">
            AND (name LIKE CONCAT('%', #{keywords}, '%')
                 OR code LIKE CONCAT('%', #{keywords}, '%')
                 OR sql_text LIKE CONCAT('%', #{keywords}, '%'))
        </if>
        <if test="datasourceId != null">
            AND datasource_id = #{datasourceId}
        </if>
        <if test="categoryId != null and categoryId == 0">
            AND category_id IS NULL
        </if>
        <if test="categoryId != null and categoryId != 0">
            AND category_id IN (
                WITH RECURSIVE category_tree AS (
                    SELECT id, tenant_id FROM goview_category
                    WHERE id = #{categoryId} AND tenant_id = #{tenantId}
                      AND biz_type = 'dataset' AND deleted = 0
                    UNION ALL
                    SELECT c.id, c.tenant_id FROM goview_category c
                    INNER JOIN category_tree t ON c.parent_id = t.id
                    WHERE c.tenant_id = #{tenantId} AND c.biz_type = 'dataset' AND c.deleted = 0
                )
                SELECT id FROM category_tree
            )
        </if>
        ORDER BY update_time DESC, id DESC
        </script>
        """)
    IPage<GoviewDatasetDO> selectDatasetPage(IPage<GoviewDatasetDO> page,
        @Param("tenantId") Long tenantId,
        @Param("keywords") String keywords,
        @Param("datasourceId") Long datasourceId,
        @Param("categoryId") Long categoryId);

    /**
     * 查询设计器下拉所需的数据集选项，仅返回白名单列。
     *
     * @param tenantId 租户 ID
     * @param status   启用状态值
     * @param keyword  编码或名称关键词，为空时不筛选
     * @param limit    返回条数上限
     * @return 数据集选项
     */
    @Select("""
        <script>
        SELECT code, name, max_rows, params_json
        FROM goview_dataset
        WHERE tenant_id = #{tenantId} AND status = #{status} AND deleted = 0
        <if test="keyword != null and keyword != ''">
            AND (code LIKE CONCAT('%', #{keyword}, '%')
                 OR name LIKE CONCAT('%', #{keyword}, '%'))
        </if>
        ORDER BY update_time DESC, id DESC
        LIMIT #{limit}
        </script>
        """)
    List<GoviewDatasetDO> selectOptions(@Param("tenantId") Long tenantId,
        @Param("status") Integer status, @Param("keyword") String keyword,
        @Param("limit") int limit);

    /**
     * 根据 ID 查询数据集。
     *
     * @param id       数据集 ID
     * @param tenantId 租户 ID
     * @return 数据集，不存在时返回 {@code null}
     */
    @Select("""
        SELECT id, tenant_id, category_id, datasource_id, code, name, sql_text, params_json,
               max_rows, cache_seconds, status, remarks, create_user, create_time, update_user,
               update_time
        FROM goview_dataset
        WHERE id = #{id} AND tenant_id = #{tenantId} AND deleted = 0
        """)
    GoviewDatasetDO selectByIdAndTenant(@Param("id") Long id,
        @Param("tenantId") Long tenantId);

    /**
     * 根据编码查询数据集。
     *
     * @param code     编码
     * @param tenantId 租户 ID
     * @return 数据集，不存在时返回 {@code null}
     */
    @Select("""
        SELECT id, tenant_id, category_id, datasource_id, code, name, sql_text, params_json,
               max_rows, cache_seconds, status, remarks, create_user, create_time, update_user,
               update_time
        FROM goview_dataset
        WHERE code = #{code} AND tenant_id = #{tenantId} AND deleted = 0
        """)
    GoviewDatasetDO selectByCode(@Param("code") String code,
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
        FROM goview_dataset
        WHERE tenant_id = #{tenantId} AND code = #{code} AND deleted = 0
        <if test="excludeId != null">
            AND id != #{excludeId}
        </if>
        </script>
        """)
    long countByCode(@Param("tenantId") Long tenantId, @Param("code") String code,
        @Param("excludeId") Long excludeId);

    /**
     * 统计引用指定数据源的数据集数量。
     *
     * @param tenantId     租户 ID
     * @param datasourceId 数据源 ID
     * @return 数量
     */
    @Select("""
        SELECT COUNT(1)
        FROM goview_dataset
        WHERE tenant_id = #{tenantId} AND datasource_id = #{datasourceId} AND deleted = 0
        """)
    long countByDatasource(@Param("tenantId") Long tenantId,
        @Param("datasourceId") Long datasourceId);

    /**
     * 统计归属指定分类的数据集数量。
     *
     * @param tenantId   租户 ID
     * @param categoryId 分类 ID
     * @return 数量
     */
    @Select("""
        SELECT COUNT(1)
        FROM goview_dataset
        WHERE tenant_id = #{tenantId} AND category_id = #{categoryId} AND deleted = 0
        """)
    long countByCategory(@Param("tenantId") Long tenantId,
        @Param("categoryId") Long categoryId);

    /**
     * 修改数据集归属分类。
     *
     * @param id         数据集 ID
     * @param tenantId   租户 ID
     * @param categoryId 分类 ID，为 {@code null} 时清空
     * @param userId     操作用户 ID
     * @param updateTime 修改时间
     * @return 影响行数
     */
    @Update("""
        UPDATE goview_dataset
        SET category_id = #{categoryId}, update_user = #{userId}, update_time = #{updateTime}
        WHERE id = #{id} AND tenant_id = #{tenantId} AND deleted = 0
        """)
    int updateCategory(@Param("id") Long id, @Param("tenantId") Long tenantId,
        @Param("categoryId") Long categoryId, @Param("userId") Long userId,
        @Param("updateTime") LocalDateTime updateTime);

    /**
     * 逻辑删除数据集。
     *
     * @param id         数据集 ID
     * @param tenantId   租户 ID
     * @param userId     操作用户 ID
     * @param updateTime 删除时间
     * @return 影响行数
     */
    @Update("""
        UPDATE goview_dataset
        SET deleted = id, update_user = #{userId}, update_time = #{updateTime}
        WHERE id = #{id} AND tenant_id = #{tenantId} AND deleted = 0
        """)
    int markDeleted(@Param("id") Long id, @Param("tenantId") Long tenantId,
        @Param("userId") Long userId, @Param("updateTime") LocalDateTime updateTime);
}

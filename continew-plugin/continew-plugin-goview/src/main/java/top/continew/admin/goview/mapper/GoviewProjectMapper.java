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
import top.continew.admin.goview.model.entity.GoviewProjectDO;
import top.continew.starter.data.mapper.BaseMapper;

import java.time.LocalDateTime;
import java.util.List;

/**
 * GoView 大屏项目 Mapper
 *
 * <p>
 * 语句均显式携带租户与 {@code deleted = 0} 条件，不依赖租户插件与逻辑删除的自动拼接。
 * </p>
 *
 * @author wyf
 * @since 5.0.0
 */
@Mapper
public interface GoviewProjectMapper extends BaseMapper<GoviewProjectDO> {

    /**
     * 分页查询项目（不含内容列）
     *
     * @param page     分页参数
     * @param tenantId 租户 ID
     * @param keywords 项目名称关键词
     * @return 分页结果
     */
    @Select("""
        <script>
        SELECT id, tenant_id, project_name, state, index_image, remarks, published_version, version,
               create_user, create_time, update_user, update_time
        FROM goview_project
        WHERE tenant_id = #{tenantId} AND deleted = 0
        <if test="keywords != null and keywords != ''">
            AND project_name LIKE CONCAT('%', #{keywords}, '%')
        </if>
        ORDER BY update_time DESC, id DESC
        </script>
        """)
    IPage<GoviewProjectDO> selectProjectPage(IPage<GoviewProjectDO> page,
        @Param("tenantId") Long tenantId,
        @Param("keywords") String keywords);

    /**
     * 根据 ID 查询项目
     *
     * @param id       项目 ID
     * @param tenantId 租户 ID
     * @return 项目，不存在时返回 {@code null}
     */
    @Select("""
        SELECT id, tenant_id, project_name, state, index_image, remarks, draft_content, published_content,
               published_version, version, create_user, create_time, update_user, update_time
        FROM goview_project
        WHERE id = #{id} AND tenant_id = #{tenantId} AND deleted = 0
        """)
    GoviewProjectDO selectProject(@Param("id") Long id, @Param("tenantId") Long tenantId);

    /**
     * 保存草稿（乐观锁：仅当版本一致时更新）
     *
     * @param id         项目 ID
     * @param tenantId   租户 ID
     * @param content    草稿内容
     * @param version    期望的当前版本
     * @param userId     操作用户 ID
     * @param updateTime 修改时间
     * @return 影响行数，为 0 表示版本冲突或项目不存在
     */
    @Update("""
        UPDATE goview_project
        SET draft_content = #{content}, version = version + 1,
            update_user = #{userId}, update_time = #{updateTime}
        WHERE id = #{id} AND tenant_id = #{tenantId} AND deleted = 0 AND version = #{version}
        """)
    int updateDraft(@Param("id") Long id, @Param("tenantId") Long tenantId,
        @Param("content") String content, @Param("version") Long version,
        @Param("userId") Long userId,
        @Param("updateTime") LocalDateTime updateTime);

    /**
     * 将草稿快照为已发布内容
     *
     * @param id         项目 ID
     * @param tenantId   租户 ID
     * @param state      目标发布状态
     * @param userId     操作用户 ID
     * @param updateTime 修改时间
     * @return 影响行数
     */
    @Update("""
        UPDATE goview_project
        SET published_content = draft_content, published_version = published_version + 1,
            state = #{state}, version = version + 1, update_user = #{userId}, update_time = #{updateTime}
        WHERE id = #{id} AND tenant_id = #{tenantId} AND deleted = 0
        """)
    int publishDraft(@Param("id") Long id, @Param("tenantId") Long tenantId,
        @Param("state") int state,
        @Param("userId") Long userId, @Param("updateTime") LocalDateTime updateTime);

    /**
     * 修改发布状态（不改动已发布快照）
     *
     * @param id         项目 ID
     * @param tenantId   租户 ID
     * @param state      目标发布状态
     * @param userId     操作用户 ID
     * @param updateTime 修改时间
     * @return 影响行数
     */
    @Update("""
        UPDATE goview_project
        SET state = #{state}, update_user = #{userId}, update_time = #{updateTime}
        WHERE id = #{id} AND tenant_id = #{tenantId} AND deleted = 0
        """)
    int updateState(@Param("id") Long id, @Param("tenantId") Long tenantId,
        @Param("state") int state,
        @Param("userId") Long userId, @Param("updateTime") LocalDateTime updateTime);

    /**
     * 修改项目基本信息（为 {@code null} 的字段不更新）
     *
     * @param id         项目 ID
     * @param tenantId   租户 ID
     * @param projectName 项目名称
     * @param indexImage 缩略图地址
     * @param remarks    备注
     * @param userId     操作用户 ID
     * @param updateTime 修改时间
     * @return 影响行数
     */
    @Update("""
        <script>
        UPDATE goview_project
        <set>
            <if test="projectName != null">project_name = #{projectName},</if>
            <if test="indexImage != null">index_image = #{indexImage},</if>
            <if test="remarks != null">remarks = #{remarks},</if>
            update_user = #{userId}, update_time = #{updateTime},
        </set>
        WHERE id = #{id} AND tenant_id = #{tenantId} AND deleted = 0
        </script>
        """)
    int updateInfo(@Param("id") Long id, @Param("tenantId") Long tenantId,
        @Param("projectName") String projectName, @Param("indexImage") String indexImage,
        @Param("remarks") String remarks, @Param("userId") Long userId,
        @Param("updateTime") LocalDateTime updateTime);

    /**
     * 逻辑删除项目
     *
     * @param ids       项目 ID 列表
     * @param tenantId  租户 ID
     * @param userId    操作用户 ID
     * @param updateTime 删除时间
     * @return 影响行数
     */
    @Update("""
        <script>
        UPDATE goview_project
        SET deleted = id, update_user = #{userId}, update_time = #{updateTime}
        WHERE tenant_id = #{tenantId} AND deleted = 0
          AND id IN
          <foreach collection="ids" item="item" open="(" separator="," close=")">#{item}</foreach>
        </script>
        """)
    int deleteByIds(@Param("ids") List<Long> ids, @Param("tenantId") Long tenantId,
        @Param("userId") Long userId, @Param("updateTime") LocalDateTime updateTime);
}

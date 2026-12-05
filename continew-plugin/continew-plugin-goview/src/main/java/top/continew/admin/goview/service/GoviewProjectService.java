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

package top.continew.admin.goview.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.springframework.web.multipart.MultipartFile;
import top.continew.admin.goview.auth.GoviewPrincipal;
import top.continew.admin.goview.model.req.GoviewProjectCreateReq;
import top.continew.admin.goview.model.req.GoviewProjectEditReq;
import top.continew.admin.goview.model.resp.GoviewProjectDetailResp;
import top.continew.admin.goview.model.resp.GoviewProjectItemResp;
import top.continew.admin.goview.model.resp.GoviewUploadResp;

import java.io.IOException;
import java.util.List;

/**
 * GoView 大屏项目业务接口
 *
 * <p>
 * 所有方法以调用主体（{@link GoviewPrincipal}）携带的租户 ID 隔离数据，不读取请求头中的租户。
 * </p>
 *
 * @author wyf
 * @since 5.0.0
 */
public interface GoviewProjectService {

    /**
     * 分页查询项目。
     *
     * @param page      页码（从 1 开始）
     * @param size      每页条数
     * @param keywords  项目名称关键词
     * @param categoryId 分类 ID（0：未分类；为空：不过滤）
     * @param principal 调用主体
     * @return 分页结果
     */
    Page<GoviewProjectItemResp> page(long page, long size, String keywords, Long categoryId,
        GoviewPrincipal principal);

    /**
     * 创建项目。
     *
     * @param req       创建参数
     * @param principal 调用主体
     * @return 项目 ID
     */
    String create(GoviewProjectCreateReq req, GoviewPrincipal principal);

    /**
     * 查询项目内容：查看范围返回已发布快照，设计范围返回草稿。
     *
     * @param id        项目 ID
     * @param principal 调用主体
     * @return 项目详情
     */
    GoviewProjectDetailResp getData(Long id, GoviewPrincipal principal);

    /**
     * 保存草稿（乐观锁，冲突时抛出 409）。
     *
     * @param id        项目 ID
     * @param content   草稿内容
     * @param version   客户端上次读取到的版本，为 {@code null} 时以当前版本为准
     * @param principal 调用主体
     */
    void saveData(Long id, String content, Long version, GoviewPrincipal principal);

    /**
     * 修改项目基本信息。
     *
     * @param req       编辑参数
     * @param principal 调用主体
     */
    void edit(GoviewProjectEditReq req, GoviewPrincipal principal);

    /**
     * 删除项目。
     *
     * @param ids       项目 ID 列表
     * @param principal 调用主体
     */
    void delete(List<Long> ids, GoviewPrincipal principal);

    /**
     * 发布（草稿快照为已发布内容）或取消发布（仅变更状态）。
     *
     * @param id        项目 ID
     * @param state     发布状态（1：发布；-1：取消发布）
     * @param principal 调用主体
     */
    void publish(Long id, Integer state, GoviewPrincipal principal);

    /**
     * 上传文件，委托系统文件服务。
     *
     * @param file 文件
     * @return 文件名称与访问地址
     * @throws IOException 上传失败
     */
    GoviewUploadResp upload(MultipartFile file) throws IOException;
}

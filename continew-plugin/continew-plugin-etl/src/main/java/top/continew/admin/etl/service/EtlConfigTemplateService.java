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

package top.continew.admin.etl.service;

import top.continew.admin.common.base.service.BaseService;
import top.continew.admin.etl.model.entity.EtlConfigTemplateDO;
import top.continew.admin.etl.model.query.EtlConfigTemplateQuery;
import top.continew.admin.etl.model.req.EtlConfigTemplateReq;
import top.continew.admin.etl.model.resp.EtlConfigTemplateResp;
import top.continew.starter.data.service.IService;

import java.util.List;

/**
 * ETL 配置模板业务接口
 *
 * @author continew
 * @since 2026/7/22
 */
public interface EtlConfigTemplateService extends
    BaseService<EtlConfigTemplateResp, EtlConfigTemplateResp, EtlConfigTemplateQuery, EtlConfigTemplateReq>,
    IService<EtlConfigTemplateDO> {

    /**
     * 查询启用的模板列表
     *
     * @return 启用的模板列表
     */
    List<EtlConfigTemplateResp> listEnabled();
}

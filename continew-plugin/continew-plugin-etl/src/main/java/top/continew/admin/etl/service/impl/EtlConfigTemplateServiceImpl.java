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

package top.continew.admin.etl.service.impl;

import cn.hutool.core.bean.BeanUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import org.springframework.stereotype.Service;
import top.continew.admin.common.base.service.BaseServiceImpl;
import top.continew.admin.common.enums.DisEnableStatusEnum;
import top.continew.admin.etl.annotation.ConditionalOnEnabledEtl;
import top.continew.admin.etl.mapper.EtlConfigTemplateMapper;
import top.continew.admin.etl.model.entity.EtlConfigTemplateDO;
import top.continew.admin.etl.model.query.EtlConfigTemplateQuery;
import top.continew.admin.etl.model.req.EtlConfigTemplateReq;
import top.continew.admin.etl.model.resp.EtlConfigTemplateResp;
import top.continew.admin.etl.service.EtlConfigTemplateService;

import java.util.List;

/**
 * ETL 配置模板业务实现
 *
 * @author continew
 * @since 2026/7/22
 */
@SuppressWarnings("checkstyle:LineLength")
@Service
@ConditionalOnEnabledEtl
public class EtlConfigTemplateServiceImpl
    extends
    BaseServiceImpl<EtlConfigTemplateMapper, EtlConfigTemplateDO, EtlConfigTemplateResp, EtlConfigTemplateResp, EtlConfigTemplateQuery, EtlConfigTemplateReq>
    implements EtlConfigTemplateService {

    @Override
    public List<EtlConfigTemplateResp> listEnabled() {
        List<EtlConfigTemplateDO> list =
            baseMapper.selectList(Wrappers.lambdaQuery(EtlConfigTemplateDO.class)
                .eq(EtlConfigTemplateDO::getStatus, DisEnableStatusEnum.ENABLE)
                .orderByAsc(EtlConfigTemplateDO::getSort));
        return BeanUtil.copyToList(list, EtlConfigTemplateResp.class);
    }
}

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

import org.springframework.stereotype.Service;
import top.continew.admin.common.base.service.BaseServiceImpl;
import top.continew.admin.etl.mapper.EtlSqlHistoryMapper;
import top.continew.admin.etl.model.entity.EtlSqlHistoryDO;
import top.continew.admin.etl.model.query.EtlSqlHistoryQuery;
import top.continew.admin.etl.model.resp.EtlSqlHistoryResp;
import top.continew.admin.etl.service.EtlSqlHistoryService;

/**
 * ETL SQL 执行历史业务实现
 *
 * @author continew
 * @since 2026/7/24
 */
@Service
public class EtlSqlHistoryServiceImpl extends
    BaseServiceImpl<EtlSqlHistoryMapper, EtlSqlHistoryDO, EtlSqlHistoryResp, EtlSqlHistoryResp, EtlSqlHistoryQuery, EtlSqlHistoryResp>
    implements EtlSqlHistoryService {
}

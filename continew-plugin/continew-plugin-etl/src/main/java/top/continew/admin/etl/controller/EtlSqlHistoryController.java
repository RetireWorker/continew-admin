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

package top.continew.admin.etl.controller;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RestController;
import top.continew.admin.common.base.controller.BaseController;
import top.continew.admin.etl.annotation.ConditionalOnEnabledEtl;
import top.continew.admin.etl.model.query.EtlSqlHistoryQuery;
import top.continew.admin.etl.model.resp.EtlSqlHistoryResp;
import top.continew.admin.etl.service.EtlSqlHistoryService;
import top.continew.starter.extension.crud.annotation.CrudRequestMapping;
import top.continew.starter.extension.crud.enums.Api;

/**
 * ETL SQL 执行历史 API
 *
 * @author continew
 * @since 2026/7/24
 */
@Tag(name = "ETL SQL 执行历史 API")
@RestController
@ConditionalOnEnabledEtl
@RequiredArgsConstructor
@CrudRequestMapping(value = "/etl/sql-history", api = {Api.PAGE, Api.GET, Api.DELETE})
public class EtlSqlHistoryController extends
    BaseController<EtlSqlHistoryService, EtlSqlHistoryResp, EtlSqlHistoryResp, EtlSqlHistoryQuery, EtlSqlHistoryResp> {
}

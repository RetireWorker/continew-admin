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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import top.continew.admin.etl.annotation.ConditionalOnDisabledEtl;
import top.continew.starter.web.model.R;

/**
 * ETL 默认控制器（插件禁用时的兜底控制器）
 *
 * <p>当 {@code continew.plugin.etl.enabled=false} 时激活，对所有 ETL 接口返回
 * 「ETL 插件未启用」提示，避免接口 404。</p>
 *
 * @author continew
 * @since 2026/7/21
 */
@Tag(name = "ETL 管理 API")
@RestController
@ConditionalOnDisabledEtl
@RequestMapping("/etl/**")
public class DefaultController {

    /**
     * 兜底响应：ETL 插件未启用
     *
     * @return 错误响应
     */
    @RequestMapping("/**")
    public R error() {
        return R.fail("ETL 插件未启用", "400");
    }
}

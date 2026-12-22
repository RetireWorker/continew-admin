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

package top.continew.admin.etl.model.resp;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;

/**
 * 配置模板响应
 *
 * @author continew
 * @since 2026/7/22
 */
@Data
@NoArgsConstructor
@Schema(description = "配置模板响应")
public class ConfigTemplateResp implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 模板名称
     */
    @Schema(description = "模板名称")
    private String name;

    /**
     * 模板配置 JSON
     */
    @Schema(description = "模板配置 JSON")
    private String configJson;

    /**
     * 构造配置模板响应
     *
     * @param name       模板名称
     * @param configJson 模板配置 JSON
     */
    public ConfigTemplateResp(String name, String configJson) {
        this.name = name;
        this.configJson = configJson;
    }
}

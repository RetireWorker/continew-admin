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

import java.io.Serial;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * DAG 校验结果
 *
 * <p>
 * 用于 {@code EtlDagController} 的校验接口返回，包含校验是否通过、错误列表和警告列表。
 * </p>
 *
 * @author continew
 * @since 2026/7/28
 */
@Data
@Schema(description = "DAG 校验结果")
public class DagValidationResult implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 校验是否通过
     */
    @Schema(description = "校验是否通过")
    private boolean valid;

    /**
     * 错误列表（校验不通过的原因，非空时 valid=false）
     */
    @Schema(description = "错误列表")
    private List<String> errors = new ArrayList<>();

    /**
     * 警告列表（不影响校验通过，但提示用户潜在问题）
     */
    @Schema(description = "警告列表")
    private List<String> warnings = new ArrayList<>();

    /**
     * 默认构造（valid 默认为 true，校验过程中发现错误置为 false）
     */
    public DagValidationResult() {
        this.valid = true;
    }

    /**
     * 添加错误信息
     *
     * @param error 错误信息
     */
    public void addError(String error) {
        this.errors.add(error);
        this.valid = false;
    }

    /**
     * 添加警告信息
     *
     * @param warning 警告信息
     */
    public void addWarning(String warning) {
        this.warnings.add(warning);
    }
}

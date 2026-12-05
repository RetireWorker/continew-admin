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

package top.continew.admin.goview.controller;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import top.continew.admin.goview.exception.GoviewException;
import top.continew.starter.web.model.R;

/**
 * GoView 数据源与数据集管理 API 异常处理
 *
 * <p>
 * 保留业务异常携带的 HTTP 状态码，使跨租户或已删除资源按 404 返回；普通业务失败仍为 HTTP 200
 * 加统一响应体。
 * </p>
 *
 * @author wyf
 * @since 5.0.0
 */
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = {GoviewDataSourceController.class,
    GoviewDatasetController.class, GoviewCategoryController.class})
public class GoviewAdminExceptionHandler {

    /**
     * 处理 GoView 业务异常。
     *
     * @param e 异常
     * @return 统一响应
     */
    @ExceptionHandler(GoviewException.class)
    public ResponseEntity<R> handleGoviewException(GoviewException e) {
        HttpStatus status = e.getHttpStatus() >= 400
            ? HttpStatus.valueOf(e.getHttpStatus())
            : HttpStatus.OK;
        return ResponseEntity.status(status).body(R.fail(String.valueOf(e.getCode()), e
            .getMessage()));
    }
}

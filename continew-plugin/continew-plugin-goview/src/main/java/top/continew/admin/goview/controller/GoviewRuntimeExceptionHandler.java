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

import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import top.continew.admin.goview.exception.GoviewAuthException;
import top.continew.admin.goview.exception.GoviewException;
import top.continew.admin.goview.model.GoViewResult;
import top.continew.starter.core.exception.BusinessException;

/**
 * GoView 运行时异常处理
 *
 * <p>
 * 仅作用于 {@link GoviewRuntimeController}，把异常转换为 GoView 信封：
 * 业务失败回 HTTP 200 + {@code code=500}，冲突回 409，内容超限回 413，
 * 其余按异常携带的 HTTP 状态码返回。
 * </p>
 *
 * @author wyf
 * @since 5.0.0
 */
@Slf4j
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = GoviewRuntimeController.class)
public class GoviewRuntimeExceptionHandler {

    private static final String BAD_REQUEST_MESSAGE = "请求参数不正确";

    /**
     * 处理认证异常。
     *
     * @param e 异常
     * @return 401 响应
     */
    @ExceptionHandler(GoviewAuthException.class)
    public ResponseEntity<GoViewResult<Void>> handleAuthException(GoviewAuthException e) {
        return this.build(HttpStatus.UNAUTHORIZED, e.getMessage());
    }

    /**
     * 处理业务异常。
     *
     * @param e 异常
     * @return GoView 信封响应
     */
    @ExceptionHandler(GoviewException.class)
    public ResponseEntity<GoViewResult<Void>> handleGoviewException(GoviewException e) {
        return this.build(HttpStatus.valueOf(e.getHttpStatus()), e.getMessage());
    }

    /**
     * 处理文件服务抛出的业务异常（如不支持的文件类型）。
     *
     * @param e 异常
     * @return GoView 信封响应
     */
    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<GoViewResult<Void>> handleBusinessException(BusinessException e) {
        return this.build(HttpStatus.OK, e.getMessage());
    }

    /**
     * 处理参数校验与解析异常。
     *
     * @param e 异常
     * @return GoView 信封响应
     */
    @ExceptionHandler({BindException.class, HandlerMethodValidationException.class,
        MissingServletRequestParameterException.class, MissingServletRequestPartException.class,
        MethodArgumentTypeMismatchException.class, HttpMessageNotReadableException.class})
    public ResponseEntity<GoViewResult<Void>> handleBadRequestException(Exception e) {
        String message = e instanceof BindException bindException && !bindException.getFieldErrors()
            .isEmpty() ? bindException.getFieldErrors().get(0).getDefaultMessage()
                : BAD_REQUEST_MESSAGE;
        return this.build(HttpStatus.OK, message);
    }

    /**
     * 处理上传超限异常。
     *
     * @param e 异常
     * @return 413 响应
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<GoViewResult<Void>> handleUploadSizeExceededException(
        MaxUploadSizeExceededException e) {
        return this.build(HttpStatus.PAYLOAD_TOO_LARGE, "上传文件超过大小限制");
    }

    /**
     * 处理未预期异常。
     *
     * @param e 异常
     * @return GoView 信封响应
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<GoViewResult<Void>> handleException(Exception e) {
        log.error("GoView 运行时处理失败", e);
        return this.build(HttpStatus.OK, "服务器异常，请稍后重试");
    }

    private ResponseEntity<GoViewResult<Void>> build(HttpStatus status, String message) {
        int code = status.value() >= 400 ? status.value() : GoViewResult.FAILURE;
        return ResponseEntity.status(status).body(GoViewResult.fail(code, message));
    }
}

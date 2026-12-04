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

package top.continew.admin.goview.support;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import top.continew.admin.goview.exception.GoviewException;
import top.continew.admin.goview.model.req.GoviewDatasetParamReq;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * GoView 数据集参数工具
 *
 * <p>
 * 解析 {@code params_json}，校验声明唯一性，并按声明补齐默认值与必填校验；字符串参数按声明类型
 * 转换为 JDBC 可识别的数字、布尔或时间对象。
 * </p>
 *
 * @author wyf
 * @since 5.0.0
 */
public final class GoviewDatasetParamUtils {

    private GoviewDatasetParamUtils() {
    }

    /**
     * 解析参数定义。
     *
     * @param paramsJson 参数定义 JSON
     * @return 参数定义列表，未配置时返回空列表
     */
    public static List<GoviewDatasetParamReq> parse(String paramsJson) {
        if (StrUtil.isBlank(paramsJson)) {
            return List.of();
        }
        try {
            List<GoviewDatasetParamReq> params = JSONUtil
                .toList(paramsJson, GoviewDatasetParamReq.class);
            return params == null ? List.of() : params;
        } catch (RuntimeException e) {
            throw GoviewException.business("数据集参数配置不合法");
        }
    }

    /**
     * 校验参数定义。
     *
     * @param params 参数定义
     * @throws GoviewException 参数名为空或重复
     */
    public static void checkDefinitions(List<GoviewDatasetParamReq> params) {
        if (params == null || params.isEmpty()) {
            return;
        }
        Set<String> names = new LinkedHashSet<>();
        for (GoviewDatasetParamReq param : params) {
            if (param == null || StrUtil.isBlank(param.getName())) {
                throw GoviewException.business("参数名不能为空");
            }
            if (!names.add(param.getName())) {
                throw GoviewException.business("参数名重复：" + param.getName());
            }
        }
    }

    /**
     * 提取参数名。
     *
     * @param params 参数定义
     * @return 参数名集合
     */
    public static Set<String> names(List<GoviewDatasetParamReq> params) {
        Set<String> names = new LinkedHashSet<>();
        if (params != null) {
            params.forEach(param -> names.add(param.getName()));
        }
        return names;
    }

    /**
     * 按声明解析请求参数。
     *
     * @param declared 参数定义
     * @param params   请求参数
     * @return 补齐默认值后的参数
     * @throws GoviewException 必填参数缺失或格式不正确
     */
    public static Map<String, Object> resolve(List<GoviewDatasetParamReq> declared,
        Map<String, Object> params) {
        Map<String, Object> resolved = new LinkedHashMap<>();
        if (declared == null || declared.isEmpty()) {
            return resolved;
        }
        Map<String, Object> input = params == null ? Map.of() : params;
        for (GoviewDatasetParamReq param : declared) {
            Object value = input.get(param.getName());
            if (isMissing(value)) {
                value = StrUtil.isBlank(param.getDefaultValue()) ? null : param.getDefaultValue();
            }
            if (isMissing(value)) {
                if (Boolean.TRUE.equals(param.getRequired())) {
                    throw GoviewException.business("参数缺失：" + param.getName());
                }
                resolved.put(param.getName(), null);
                continue;
            }
            resolved.put(param.getName(), convert(param.getName(), param.getType(), value));
        }
        return resolved;
    }

    private static boolean isMissing(Object value) {
        return value == null || value instanceof String string && string.isBlank();
    }

    private static Object convert(String name, String type, Object value) {
        if (StrUtil.isBlank(type)) {
            return value;
        }
        String normalized = type.trim().toLowerCase(Locale.ROOT);
        try {
            return switch (normalized) {
                case "number", "int", "integer", "long", "decimal" ->
                    value instanceof Number ? value : new BigDecimal(value.toString());
                case "boolean", "bool" ->
                    value instanceof Boolean ? value : Boolean.parseBoolean(value.toString());
                case "date" ->
                    value instanceof LocalDate ? value : LocalDate.parse(value.toString());
                case "datetime" -> parseDateTime(value);
                default -> value;
            };
        } catch (RuntimeException e) {
            throw GoviewException.business("参数格式不正确：" + name);
        }
    }

    private static Object parseDateTime(Object value) {
        if (value instanceof LocalDateTime) {
            return value;
        }
        String text = value.toString();
        try {
            return LocalDateTime.parse(text);
        } catch (DateTimeParseException e) {
            return Timestamp.valueOf(text).toLocalDateTime();
        }
    }

    /**
     * 复制参数定义
     *
     * @param params 参数定义
     * @return 副本
     */
    public static List<GoviewDatasetParamReq> copy(List<GoviewDatasetParamReq> params) {
        return params == null ? new ArrayList<>() : new ArrayList<>(params);
    }
}

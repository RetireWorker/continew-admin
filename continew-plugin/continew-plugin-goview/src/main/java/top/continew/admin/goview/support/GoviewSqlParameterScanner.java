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

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * SQL 命名参数扫描器
 *
 * <p>
 * 跳过字符串、标识符与注释后提取 {@code :name} 参数，同时识别位置参数 {@code ?} 与
 * {@code ${}} 占位符。PostgreSQL 的 {@code ::} 类型转换不视为参数。
 * </p>
 *
 * @author wyf
 * @since 5.0.0
 */
public final class GoviewSqlParameterScanner {

    private GoviewSqlParameterScanner() {
    }

    /**
     * 扫描 SQL 参数。
     *
     * @param sql SQL 文本
     * @return 扫描结果
     */
    public static ScanResult scan(String sql) {
        Set<String> names = new LinkedHashSet<>();
        boolean positional = false;
        boolean dollarBrace = false;
        int index = 0;
        while (index < sql.length()) {
            char current = sql.charAt(index);
            if (current == '\'' || current == '"' || current == '`') {
                index = skipQuoted(sql, index, current);
                continue;
            }
            if (current == '-' && index + 1 < sql.length() && sql.charAt(index + 1) == '-') {
                index = skipLineComment(sql, index + 2);
                continue;
            }
            if (current == '#') {
                index = skipLineComment(sql, index + 1);
                continue;
            }
            if (current == '/' && index + 1 < sql.length() && sql.charAt(index + 1) == '*') {
                index = skipBlockComment(sql, index + 2);
                continue;
            }
            if (current == '?') {
                positional = true;
                index++;
                continue;
            }
            if (current == '$' && index + 1 < sql.length() && sql.charAt(index + 1) == '{') {
                dollarBrace = true;
                index += 2;
                continue;
            }
            if (current == ':') {
                if (index + 1 < sql.length() && sql.charAt(index + 1) == ':') {
                    index += 2;
                    continue;
                }
                int start = index + 1;
                if (start < sql.length() && isNameStart(sql.charAt(start))) {
                    int end = start + 1;
                    while (end < sql.length() && isNamePart(sql.charAt(end))) {
                        end++;
                    }
                    names.add(sql.substring(start, end));
                    index = end;
                    continue;
                }
            }
            index++;
        }
        return new ScanResult(names, positional, dollarBrace);
    }

    private static int skipQuoted(String sql, int start, char quote) {
        int index = start + 1;
        while (index < sql.length()) {
            char current = sql.charAt(index);
            if (current == '\\' && quote != '`') {
                index += 2;
                continue;
            }
            if (current == quote) {
                if (index + 1 < sql.length() && sql.charAt(index + 1) == quote) {
                    index += 2;
                    continue;
                }
                return index + 1;
            }
            index++;
        }
        return sql.length();
    }

    private static int skipLineComment(String sql, int start) {
        int index = start;
        while (index < sql.length() && sql.charAt(index) != '\n') {
            index++;
        }
        return index;
    }

    private static int skipBlockComment(String sql, int start) {
        int index = start;
        while (index + 1 < sql.length()) {
            if (sql.charAt(index) == '*' && sql.charAt(index + 1) == '/') {
                return index + 2;
            }
            index++;
        }
        return sql.length();
    }

    private static boolean isNameStart(char value) {
        return Character.isLetter(value) || value == '_';
    }

    private static boolean isNamePart(char value) {
        return Character.isLetterOrDigit(value) || value == '_';
    }

    /**
     * 扫描结果
     *
     * @param namedParameters    命名参数
     * @param positionalParameter 是否包含位置参数
     * @param dollarBrace        是否包含 {@code ${}} 占位符
     */
    public record ScanResult(Set<String> namedParameters, boolean positionalParameter,
        boolean dollarBrace) {
    }
}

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
import net.sf.jsqlparser.JSQLParserException;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.Statements;
import net.sf.jsqlparser.statement.select.ParenthesedSelect;
import net.sf.jsqlparser.statement.select.PlainSelect;
import net.sf.jsqlparser.statement.select.Select;
import net.sf.jsqlparser.statement.select.SetOperationList;
import net.sf.jsqlparser.statement.select.WithItem;
import top.continew.admin.goview.exception.GoviewException;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * GoView 数据集 SQL 校验器
 *
 * <p>
 * 仅允许单条只读 SELECT（含 WITH CTE）；拒绝多语句、DML/DDL、文件读写与耗时函数，
 * 并要求 SQL 中的 {@code :name} 参数与数据集声明完全一致。
 * </p>
 *
 * @author wyf
 * @since 5.0.0
 */
public final class GoviewDatasetSqlValidator {

    private static final Pattern FORBIDDEN_TOKEN_PATTERN = Pattern
        .compile(
            "(?is)\\binto\\s+(?:out|dump)file\\b|\\bload_file\\s*\\(|\\bsleep\\s*\\(|\\bbenchmark\\s*\\(");

    private GoviewDatasetSqlValidator() {
    }

    /**
     * 校验 SQL 与参数声明。
     *
     * @param sql             SQL 文本
     * @param declaredParams  数据集声明的参数名
     * @throws GoviewException 校验失败
     */
    public static void validate(String sql, Collection<String> declaredParams) {
        if (StrUtil.isBlank(sql)) {
            throw GoviewException.business("SQL 不能为空");
        }
        GoviewSqlParameterScanner.ScanResult scan = GoviewSqlParameterScanner.scan(sql);
        if (scan.dollarBrace()) {
            throw GoviewException.business("不支持 ${} 占位符，请使用 :name");
        }
        if (scan.positionalParameter()) {
            throw GoviewException.business("仅支持 :name 命名参数");
        }
        Statement statement = parseSingleStatement(sql);
        if (!(statement instanceof Select)) {
            throw GoviewException.business("仅允许只读查询（SELECT）");
        }
        validateSelectBody((Select) statement);
        if (FORBIDDEN_TOKEN_PATTERN.matcher(sql).find()) {
            throw GoviewException.business("仅允许只读查询（SELECT）");
        }
        Set<String> declared = new LinkedHashSet<>();
        if (declaredParams != null) {
            for (String param : declaredParams) {
                if (StrUtil.isNotBlank(param)) {
                    declared.add(param);
                }
            }
        }
        Set<String> undeclared = new LinkedHashSet<>(scan.namedParameters());
        undeclared.removeAll(declared);
        if (!undeclared.isEmpty()) {
            throw GoviewException.business("SQL 使用了未声明的参数：" + String.join("、", undeclared));
        }
        Set<String> unused = new LinkedHashSet<>(declared);
        unused.removeAll(scan.namedParameters());
        if (!unused.isEmpty()) {
            throw GoviewException.business("参数未在 SQL 中使用：" + String.join("、", unused));
        }
    }

    private static Statement parseSingleStatement(String sql) {
        Statements statements;
        try {
            statements = CCJSqlParserUtil.parseStatements(sql);
        } catch (JSQLParserException e) {
            throw GoviewException.business("SQL 语法不正确，请检查后重试");
        }
        if (statements.size() != 1) {
            throw GoviewException.business("仅允许单条 SQL 语句");
        }
        return statements.get(0);
    }

    private static void validateSelectBody(Select select) {
        if (select.getWithItemsList() == null) {
            validateSelectShape(select);
            return;
        }
        for (WithItem<?> item : select.getWithItemsList()) {
            if (!(item.getParenthesedStatement() instanceof Select nested)) {
                throw GoviewException.business("仅允许只读查询（SELECT）");
            }
            validateSelectBody(nested);
        }
        validateSelectShape(select);
    }

    private static void validateSelectShape(Select select) {
        if (select instanceof PlainSelect plainSelect) {
            boolean writesIntoTable = plainSelect.getIntoTables() != null && !plainSelect
                .getIntoTables().isEmpty() || plainSelect.getIntoTempTable() != null;
            if (writesIntoTable || plainSelect.getMySqlSelectIntoClause() != null) {
                throw GoviewException.business("仅允许只读查询（SELECT）");
            }
        } else if (select instanceof SetOperationList setOperationList) {
            for (Select branch : setOperationList.getSelects()) {
                validateSelectBody(branch);
            }
        } else if (select instanceof ParenthesedSelect parenthesedSelect) {
            validateSelectBody(parenthesedSelect.getSelect());
        }
    }
}

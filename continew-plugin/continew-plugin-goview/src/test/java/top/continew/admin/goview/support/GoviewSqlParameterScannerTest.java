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

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * SQL 命名参数扫描器测试
 *
 * @author wyf
 * @since 5.0.0
 */
class GoviewSqlParameterScannerTest {

    @Test
    void shouldScanNamedParametersInOrder() {
        GoviewSqlParameterScanner.ScanResult result = GoviewSqlParameterScanner
            .scan("SELECT * FROM t WHERE a = :first AND b = :second");

        assertThat(result.namedParameters()).containsExactly("first", "second");
        assertThat(result.positionalParameter()).isFalse();
        assertThat(result.dollarBrace()).isFalse();
    }

    @Test
    void shouldIgnoreQuotedTextAndComments() {
        String sql = "SELECT ':one', \"two:three\", `four:five` -- :six\n"
            + " FROM t WHERE a = :real /* :seven */";

        GoviewSqlParameterScanner.ScanResult result = GoviewSqlParameterScanner.scan(sql);

        assertThat(result.namedParameters()).containsExactly("real");
    }

    @Test
    void shouldDetectPositionalAndDollarBracePlaceholders() {
        GoviewSqlParameterScanner.ScanResult result = GoviewSqlParameterScanner
            .scan("SELECT * FROM ${table} WHERE id = ?");

        assertThat(result.positionalParameter()).isTrue();
        assertThat(result.dollarBrace()).isTrue();
    }

    @Test
    void shouldIgnorePostgresCastOperator() {
        GoviewSqlParameterScanner.ScanResult result = GoviewSqlParameterScanner
            .scan("SELECT * FROM t WHERE created_at >= :start::timestamp");

        assertThat(result.namedParameters()).containsExactly("start");
    }
}

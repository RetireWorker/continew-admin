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
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import top.continew.admin.goview.exception.GoviewException;

import java.util.List;

/**
 * GoView 数据集 SQL 校验器测试
 *
 * @author wyf
 * @since 5.0.0
 */
class GoviewDatasetSqlValidatorTest {

    @Test
    void shouldAcceptSelectWithDeclaredParameter() {
        assertThatCode(() -> GoviewDatasetSqlValidator
            .validate("SELECT id, name FROM sales WHERE year = :year", List.of("year")))
            .doesNotThrowAnyException();
    }

    @Test
    void shouldAcceptCteSelect() {
        String sql = "WITH monthly AS (SELECT amount FROM sales WHERE year = :year) "
            + "SELECT SUM(amount) FROM monthly";
        assertThatCode(() -> GoviewDatasetSqlValidator.validate(sql, List.of("year")))
            .doesNotThrowAnyException();
    }

    @Test
    void shouldAcceptNestedCteSelect() {
        String sql = "WITH outer_cte AS (WITH inner_cte AS (SELECT 1 AS id) "
            + "SELECT * FROM inner_cte) SELECT * FROM outer_cte";
        assertThatCode(() -> GoviewDatasetSqlValidator.validate(sql, List.of()))
            .doesNotThrowAnyException();
    }

    @Test
    void shouldRejectDataModifyingCte() {
        assertThatThrownBy(() -> GoviewDatasetSqlValidator.validate(
            "WITH changed AS (UPDATE sales SET amount = 0 RETURNING *) SELECT * FROM changed",
            List.of())).isInstanceOf(GoviewException.class).hasMessageContaining("仅允许只读查询");
        assertThatThrownBy(() -> GoviewDatasetSqlValidator.validate(
            "WITH removed AS (DELETE FROM sales RETURNING *) SELECT * FROM removed", List.of()))
            .isInstanceOf(GoviewException.class)
            .hasMessageContaining("仅允许只读查询");
    }

    @Test
    void shouldRejectSelectIntoTable() {
        assertThatThrownBy(() -> GoviewDatasetSqlValidator
            .validate("SELECT * INTO archived_sales FROM sales", List.of()))
            .isInstanceOf(GoviewException.class)
            .hasMessageContaining("仅允许只读查询");
        assertThatThrownBy(() -> GoviewDatasetSqlValidator.validate(
            "SELECT * FROM sales UNION SELECT * INTO archived_sales FROM sales", List.of()))
            .isInstanceOf(GoviewException.class)
            .hasMessageContaining("仅允许只读查询");
    }

    @Test
    void shouldRejectUpdate() {
        assertThatThrownBy(() -> GoviewDatasetSqlValidator
            .validate("UPDATE sales SET amount = 0", List.of()))
            .isInstanceOf(GoviewException.class)
            .hasMessageContaining("仅允许只读查询");
    }

    @Test
    void shouldRejectMultipleStatements() {
        assertThatThrownBy(() -> GoviewDatasetSqlValidator
            .validate("SELECT 1; DROP TABLE sales", List.of()))
            .isInstanceOf(GoviewException.class)
            .hasMessageContaining("仅允许单条 SQL 语句");
    }

    @Test
    void shouldRejectUndeclaredParameter() {
        assertThatThrownBy(() -> GoviewDatasetSqlValidator
            .validate("SELECT * FROM sales WHERE year = :year", List.of()))
            .isInstanceOf(GoviewException.class)
            .hasMessageContaining("未声明的参数：year");
    }

    @Test
    void shouldRejectDeclaredParameterMissingFromSql() {
        assertThatThrownBy(() -> GoviewDatasetSqlValidator
            .validate("SELECT * FROM sales", List.of("year")))
            .isInstanceOf(GoviewException.class)
            .hasMessageContaining("参数未在 SQL 中使用：year");
    }

    @Test
    void shouldRejectDollarBracePlaceholder() {
        assertThatThrownBy(() -> GoviewDatasetSqlValidator
            .validate("SELECT * FROM ${table}", List.of()))
            .isInstanceOf(GoviewException.class)
            .hasMessageContaining("${}");
    }

    @Test
    void shouldRejectPositionalParameter() {
        assertThatThrownBy(() -> GoviewDatasetSqlValidator
            .validate("SELECT * FROM sales WHERE year = ?", List.of()))
            .isInstanceOf(GoviewException.class)
            .hasMessageContaining(":name");
    }

    @Test
    void shouldRejectFileAndSleepFunctions() {
        assertThatThrownBy(() -> GoviewDatasetSqlValidator
            .validate("SELECT LOAD_FILE('/etc/passwd')", List.of()))
            .isInstanceOf(GoviewException.class)
            .hasMessageContaining("仅允许只读查询");
        assertThatThrownBy(() -> GoviewDatasetSqlValidator
            .validate("SELECT * FROM sales INTO OUTFILE '/tmp/a'", List.of()))
            .isInstanceOf(GoviewException.class)
            .hasMessageContaining("仅允许只读查询");
        assertThatThrownBy(() -> GoviewDatasetSqlValidator
            .validate("SELECT * FROM sales INTO DUMPFILE '/tmp/a'", List.of()))
            .isInstanceOf(GoviewException.class)
            .hasMessageContaining("仅允许只读查询");
        assertThatThrownBy(() -> GoviewDatasetSqlValidator
            .validate("SELECT SLEEP(10)", List.of()))
            .isInstanceOf(GoviewException.class)
            .hasMessageContaining("仅允许只读查询");
    }

    @Test
    void shouldIgnoreParameterLikeTextInQuotesAndComments() {
        String sql = "SELECT * FROM sales WHERE note = ':ignored' -- :ignored\n"
            + " AND year = :year /* :ignored */";
        assertThatCode(() -> GoviewDatasetSqlValidator.validate(sql, List.of("year")))
            .doesNotThrowAnyException();
    }

    @Test
    void shouldIgnorePostgresCastOperator() {
        String sql = "SELECT * FROM sales WHERE created_at >= :start::timestamp";
        assertThatCode(() -> GoviewDatasetSqlValidator.validate(sql, List.of("start")))
            .doesNotThrowAnyException();
    }

    @Test
    void shouldRejectInvalidSyntax() {
        assertThatThrownBy(() -> GoviewDatasetSqlValidator
            .validate("SELECT FROM WHERE", List.of()))
            .isInstanceOf(GoviewException.class)
            .hasMessageContaining("SQL 语法不正确");
    }

    @Test
    void shouldRejectBlankSql() {
        GoviewException exception = org.junit.jupiter.api.Assertions.assertThrows(
            GoviewException.class, () -> GoviewDatasetSqlValidator.validate("  ", List.of()));
        assertThat(exception.getMessage()).isEqualTo("SQL 不能为空");
    }
}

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

package top.continew.admin.etl.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.Test;
import top.continew.admin.etl.config.EtlPluginProperties;
import top.continew.admin.etl.enums.EtlDbTypeEnum;
import top.continew.admin.etl.mapper.EtlJobMapper;
import top.continew.admin.etl.mapper.EtlSqlHistoryMapper;
import top.continew.admin.etl.service.impl.EtlDataSourceServiceImpl;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * DDL 生成功能验证测试
 *
 * <p>
 * 通过反射调用私有方法 quoteIdentifier 和 mapColumnType，
 * 验证从 Oracle/达梦到 MySQL/PostgreSQL 的标识符大小写和类型映射。
 * </p>
 *
 * @author wyf
 * @since 5.0.0
 */
class DdlGenerationTest {

    private final EtlDataSourceServiceImpl service = new EtlDataSourceServiceImpl(
        mock(EtlSqlHistoryMapper.class), mock(EtlJobMapper.class), new EtlPluginProperties());

    // ==================== quoteIdentifier 测试 ====================

    /**
     * Oracle/达梦源库大写字段名 -> MySQL 目标库应转小写
     */
    @Test
    void testQuoteIdentifierOracleToMysqlLowercase() throws Exception {
        String result = invokeQuoteIdentifier("USER_NAME", EtlDbTypeEnum.MYSQL);
        assertEquals("user_name", result, "Oracle 大写字段名到 MySQL 应转小写");
    }

    /**
     * Oracle/达梦源库大写表名 -> PostgreSQL 目标库应转小写
     */
    @Test
    void testQuoteIdentifierOracleToPostgresLowercase() throws Exception {
        String result = invokeQuoteIdentifier("SYS_USER", EtlDbTypeEnum.POSTGRESQL);
        assertEquals("sys_user", result, "Oracle 大写表名到 PostgreSQL 应转小写");
    }

    /**
     * Oracle/达梦源库大写字段名 -> 人大金仓目标库应转小写
     */
    @Test
    void testQuoteIdentifierOracleToKingbaseLowercase() throws Exception {
        String result = invokeQuoteIdentifier("USER_ID", EtlDbTypeEnum.KINGBASE);
        assertEquals("user_id", result, "Oracle 大写字段名到人大金仓应转小写");
    }

    /**
     * Oracle/达梦源库大写字段名 -> 华为高斯目标库应转小写
     */
    @Test
    void testQuoteIdentifierOracleToOpenGaussLowercase() throws Exception {
        String result = invokeQuoteIdentifier("USER_ID", EtlDbTypeEnum.OPENGAUSS);
        assertEquals("user_id", result, "Oracle 大写字段名到华为高斯应转小写");
    }

    /**
     * Oracle/达梦目标库：标识符应转大写
     */
    @Test
    void testQuoteIdentifierOracleTargetUppercase() throws Exception {
        assertEquals("USER_NAME", invokeQuoteIdentifier("user_name", EtlDbTypeEnum.ORACLE),
            "Oracle 目标库标识符应转大写");
        assertEquals("USER_NAME", invokeQuoteIdentifier("user_name", EtlDbTypeEnum.DAMENG),
            "达梦目标库标识符应转大写");
    }

    /**
     * SQLServer 目标库：保持原样
     */
    @Test
    void testQuoteIdentifierSqlServerNoCaseChange() throws Exception {
        String result = invokeQuoteIdentifier("UserName", EtlDbTypeEnum.SQLSERVER);
        assertEquals("UserName", result, "SQLServer 目标库标识符应保持原样");
    }

    /**
     * 含特殊字符的标识符应加引号
     */
    @Test
    void testQuoteIdentifierSpecialCharsQuoted() throws Exception {
        // MySQL 用反引号
        assertEquals("`user-name`", invokeQuoteIdentifier("USER-NAME", EtlDbTypeEnum.MYSQL),
            "MySQL 含特殊字符的标识符应用反引号包裹（注意先转小写再判断）");
        // PG 用双引号
        assertEquals("\"user-name\"", invokeQuoteIdentifier("USER-NAME", EtlDbTypeEnum.POSTGRESQL),
            "PG 含特殊字符的标识符应用双引号包裹");
    }

    /**
     * null 标识符返回空字符串
     */
    @Test
    void testQuoteIdentifierNull() throws Exception {
        assertEquals("", invokeQuoteIdentifier(null, EtlDbTypeEnum.MYSQL), "null 标识符应返回空字符串");
    }

    // ==================== mapColumnType 测试 ====================

    /**
     * Oracle NUMBER(p,s) -> MySQL DECIMAL(p,s)
     */
    @Test
    void testMapTypeNumberWithScaleToMysqlDecimal() throws Exception {
        String result = invokeMapColumnType("NUMBER", 10, 2, EtlDbTypeEnum.MYSQL);
        assertEquals("DECIMAL(10,2)", result, "Oracle NUMBER(10,2) -> MySQL DECIMAL(10,2)");
    }

    /**
     * Oracle NUMBER(p,s) -> PostgreSQL NUMERIC(p,s)
     */
    @Test
    void testMapTypeNumberWithScaleToPostgresNumeric() throws Exception {
        String result = invokeMapColumnType("NUMBER", 10, 2, EtlDbTypeEnum.POSTGRESQL);
        assertEquals("NUMERIC(10,2)", result, "Oracle NUMBER(10,2) -> PostgreSQL NUMERIC(10,2)");
    }

    /**
     * Oracle NUMBER(p) p<=10 -> MySQL INT
     */
    @Test
    void testMapTypeNumberSmallPrecisionToMysqlInt() throws Exception {
        assertEquals("INT", invokeMapColumnType("NUMBER", 10, 0, EtlDbTypeEnum.MYSQL),
            "Oracle NUMBER(10) -> MySQL INT");
        assertEquals("INT", invokeMapColumnType("NUMBER", 5, 0, EtlDbTypeEnum.MYSQL),
            "Oracle NUMBER(5) -> MySQL INT");
    }

    /**
     * Oracle NUMBER(p) p<=10 -> PostgreSQL INTEGER
     */
    @Test
    void testMapTypeNumberSmallPrecisionToPostgresInteger() throws Exception {
        assertEquals("INTEGER", invokeMapColumnType("NUMBER", 10, 0, EtlDbTypeEnum.POSTGRESQL),
            "Oracle NUMBER(10) -> PostgreSQL INTEGER");
    }

    /**
     * Oracle NUMBER(p) p>10 -> MySQL BIGINT
     */
    @Test
    void testMapTypeNumberLargePrecisionToMysqlBigint() throws Exception {
        assertEquals("BIGINT", invokeMapColumnType("NUMBER", 19, 0, EtlDbTypeEnum.MYSQL),
            "Oracle NUMBER(19) -> MySQL BIGINT");
        assertEquals("BIGINT", invokeMapColumnType("NUMBER", 11, 0, EtlDbTypeEnum.MYSQL),
            "Oracle NUMBER(11) -> MySQL BIGINT");
    }

    /**
     * Oracle NUMBER(p) p>10 -> PostgreSQL BIGINT
     */
    @Test
    void testMapTypeNumberLargePrecisionToPostgresBigint() throws Exception {
        assertEquals("BIGINT", invokeMapColumnType("NUMBER", 19, 0, EtlDbTypeEnum.POSTGRESQL),
            "Oracle NUMBER(19) -> PostgreSQL BIGINT");
    }

    /**
     * Oracle NUMBER 无精度 -> MySQL DECIMAL(10,0)
     */
    @Test
    void testMapTypeNumberNoPrecisionToMysqlDecimal() throws Exception {
        assertEquals("DECIMAL(10,0)", invokeMapColumnType("NUMBER", 0, 0, EtlDbTypeEnum.MYSQL),
            "Oracle NUMBER 无精度 -> MySQL DECIMAL(10,0)");
    }

    /**
     * Oracle NUMBER(p) -> Oracle/达梦目标保持 NUMBER(p,0)（保留 scale 0）
     */
    @Test
    void testMapTypeNumberToOracleKeepsNumber() throws Exception {
        assertEquals("NUMBER(10,0)", invokeMapColumnType("NUMBER", 10, 0, EtlDbTypeEnum.ORACLE),
            "Oracle NUMBER(10) -> Oracle 目标保持 NUMBER(10,0)");
        assertEquals("NUMBER(10,0)", invokeMapColumnType("NUMBER", 10, 0, EtlDbTypeEnum.DAMENG),
            "Oracle NUMBER(10) -> 达梦目标保持 NUMBER(10,0)");
        assertEquals("NUMBER(10,2)", invokeMapColumnType("NUMBER", 10, 2, EtlDbTypeEnum.DAMENG),
            "达梦 NUMBER(10,2) -> 达梦目标保持 NUMBER(10,2)");
    }

    /**
     * 达梦 NUMBER 精度：NUMBER(19,0) / NUMBER(6,0) 保留 scale 0，无精度兜底 NUMBER(38,0)
     */
    @Test
    void testMapTypeDamengNumberPrecisionAndScale() throws Exception {
        assertEquals("NUMBER(19,0)", invokeMapColumnType("NUMBER", 19, 0, EtlDbTypeEnum.DAMENG),
            "达梦 ID NUMBER(19,0) 应保留 scale 0");
        assertEquals("NUMBER(6,0)", invokeMapColumnType("NUMBER", 6, 0, EtlDbTypeEnum.DAMENG),
            "达梦 NUMBER_OF_APPLICANTS NUMBER(6,0) 应保留 scale 0");
        assertEquals("NUMBER(38,0)", invokeMapColumnType("NUMBER", 0, 0, EtlDbTypeEnum.DAMENG),
            "达梦无精度 NUMBER 不得输出裸 NUMBER，应兜底 NUMBER(38,0)");
        assertEquals("NUMBER(38,0)", invokeMapColumnType("NUMBER", 0, 0, EtlDbTypeEnum.ORACLE),
            "Oracle 无精度 NUMBER 不得输出裸 NUMBER，应兜底 NUMBER(38,0)");
    }

    /**
     * Oracle/达梦目标：INTEGER/BIGINT/SMALLINT/TINYINT/BOOLEAN 映射带 ",0"
     */
    @Test
    void testMapTypeIntTypesToOracleFamilyKeepScaleZero() throws Exception {
        assertEquals("NUMBER(10,0)", invokeMapColumnType("INTEGER", 0, 0, EtlDbTypeEnum.DAMENG),
            "INTEGER -> 达梦 NUMBER(10,0)");
        assertEquals("NUMBER(10,0)", invokeMapColumnType("INT", 0, 0, EtlDbTypeEnum.ORACLE),
            "INT -> Oracle NUMBER(10,0)");
        assertEquals("NUMBER(19,0)", invokeMapColumnType("BIGINT", 0, 0, EtlDbTypeEnum.DAMENG),
            "BIGINT -> 达梦 NUMBER(19,0)");
        assertEquals("NUMBER(1,0)", invokeMapColumnType("BOOLEAN", 0, 0, EtlDbTypeEnum.DAMENG),
            "BOOLEAN -> 达梦 NUMBER(1,0)");
    }

    /**
     * 达梦/Oracle 目标：TIMESTAMP 小数秒精度 decimalDigits>0 输出 TIMESTAMP(n)，=0 保持 TIMESTAMP；
     * 其它目标库既有类型输出不变
     */
    @Test
    void testMapTypeTimestampPrecision() throws Exception {
        assertEquals("TIMESTAMP(6)", invokeMapColumnType("TIMESTAMP", 26, 6, EtlDbTypeEnum.DAMENG),
            "达梦 TIMESTAMP(6) 应保留小数秒精度");
        assertEquals("TIMESTAMP(6)", invokeMapColumnType("TIMESTAMP", 0, 6, EtlDbTypeEnum.ORACLE),
            "Oracle TIMESTAMP(6) 应保留小数秒精度");
        assertEquals("TIMESTAMP", invokeMapColumnType("TIMESTAMP", 26, 0, EtlDbTypeEnum.DAMENG),
            "达梦 TIMESTAMP scale=0 保持 TIMESTAMP");
        assertEquals("TIMESTAMP(6)",
            invokeMapColumnType("TIMESTAMP", 11, 9, EtlDbTypeEnum.DAMENG),
            "达梦 TIMESTAMP 精度上限为 6，TIMESTAMP(9) 应 clamp 为 TIMESTAMP(6)");
        assertEquals("TIMESTAMP(6)", invokeMapColumnType("TIMESTAMP", 11, 7, EtlDbTypeEnum.DAMENG),
            "达梦 TIMESTAMP(7) 应 clamp 为 TIMESTAMP(6)");
        assertEquals("TIMESTAMP(9)", invokeMapColumnType("TIMESTAMP", 11, 9, EtlDbTypeEnum.ORACLE),
            "Oracle TIMESTAMP 支持 0-9，TIMESTAMP(9) 应保持原精度");
        assertEquals("TIMESTAMP(9)", invokeMapColumnType("DATETIME", 0, 9, EtlDbTypeEnum.ORACLE),
            "Oracle DATETIME 映射 TIMESTAMP 时同样保持原精度");
        assertEquals("TIMESTAMP(3)", invokeMapColumnType("DATETIME", 0, 3, EtlDbTypeEnum.DAMENG),
            "达梦 DATETIME scale=3 输出 TIMESTAMP(3)");
        assertEquals("TIMESTAMP", invokeMapColumnType("DATETIME", 0, 0, EtlDbTypeEnum.ORACLE),
            "Oracle DATETIME scale=0 保持 TIMESTAMP");
        assertEquals("DATETIME", invokeMapColumnType("TIMESTAMP", 26, 6, EtlDbTypeEnum.MYSQL),
            "MySQL TIMESTAMP 输出保持 DATETIME");
        assertEquals("DATETIME", invokeMapColumnType("DATETIME", 0, 3, EtlDbTypeEnum.SQLSERVER),
            "SQLServer DATETIME 输出保持不变");
        assertEquals("TIMESTAMP", invokeMapColumnType("TIMESTAMP", 26, 6, EtlDbTypeEnum.POSTGRESQL),
            "PostgreSQL TIMESTAMP 输出保持不变");
    }

    /**
     * Oracle NVARCHAR2 -> MySQL VARCHAR
     */
    @Test
    void testMapTypeNvarchar2ToMysqlVarchar() throws Exception {
        assertEquals("VARCHAR(100)", invokeMapColumnType("NVARCHAR2", 100, 0, EtlDbTypeEnum.MYSQL),
            "Oracle NVARCHAR2(100) -> MySQL VARCHAR(100)");
    }

    /**
     * Oracle NVARCHAR2 -> PostgreSQL VARCHAR
     */
    @Test
    void testMapTypeNvarchar2ToPostgresVarchar() throws Exception {
        assertEquals("VARCHAR(100)",
            invokeMapColumnType("NVARCHAR2", 100, 0, EtlDbTypeEnum.POSTGRESQL),
            "Oracle NVARCHAR2(100) -> PostgreSQL VARCHAR(100)");
    }

    /**
     * Oracle NVARCHAR2 -> SQLServer NVARCHAR
     */
    @Test
    void testMapTypeNvarchar2ToSqlServerNvarchar() throws Exception {
        assertEquals("NVARCHAR(100)",
            invokeMapColumnType("NVARCHAR2", 100, 0, EtlDbTypeEnum.SQLSERVER),
            "Oracle NVARCHAR2(100) -> SQLServer NVARCHAR(100)");
    }

    /**
     * Oracle NVARCHAR2 -> Oracle/达梦目标保持原类型
     */
    @Test
    void testMapTypeNvarchar2ToOracleKeepsType() throws Exception {
        assertEquals("NVARCHAR2(100)",
            invokeMapColumnType("NVARCHAR2", 100, 0, EtlDbTypeEnum.ORACLE),
            "Oracle NVARCHAR2(100) -> Oracle 目标保持 NVARCHAR2(100)");
    }

    /**
     * Oracle LONG -> MySQL LONGTEXT
     */
    @Test
    void testMapTypeLongToMySqllongText() throws Exception {
        assertEquals("LONGTEXT", invokeMapColumnType("LONG", 0, 0, EtlDbTypeEnum.MYSQL),
            "Oracle LONG -> MySQL LONGTEXT");
    }

    /**
     * Oracle LONG -> PostgreSQL TEXT
     */
    @Test
    void testMapTypeLongToPostgresText() throws Exception {
        assertEquals("TEXT", invokeMapColumnType("LONG", 0, 0, EtlDbTypeEnum.POSTGRESQL),
            "Oracle LONG -> PostgreSQL TEXT");
    }

    /**
     * Oracle LONG -> Oracle 目标保持 LONG
     */
    @Test
    void testMapTypeLongToOracleKeepsLong() throws Exception {
        assertEquals("LONG", invokeMapColumnType("LONG", 0, 0, EtlDbTypeEnum.ORACLE),
            "Oracle LONG -> Oracle 目标保持 LONG");
    }

    /**
     * Oracle DATE -> MySQL DATETIME (Oracle DATE 含时间部分)
     */
    @Test
    void testMapTypeDateToMySqldatetime() throws Exception {
        assertEquals("DATETIME", invokeMapColumnType("DATE", 0, 0, EtlDbTypeEnum.MYSQL),
            "Oracle DATE（含时间）-> MySQL DATETIME");
    }

    /**
     * Oracle BFILE -> MySQL VARCHAR(255)
     */
    @Test
    void testMapTypeBfileToMySqlvarchar() throws Exception {
        assertEquals("VARCHAR(255)", invokeMapColumnType("BFILE", 0, 0, EtlDbTypeEnum.MYSQL),
            "Oracle BFILE -> MySQL VARCHAR(255)");
    }

    /**
     * Oracle RAW -> MySQL BLOB
     */
    @Test
    void testMapTypeRawToMySqlblob() throws Exception {
        assertEquals("BLOB", invokeMapColumnType("RAW", 2000, 0, EtlDbTypeEnum.MYSQL),
            "Oracle RAW -> MySQL BLOB");
    }

    /**
     * Oracle RAW -> PostgreSQL BYTEA
     */
    @Test
    void testMapTypeRawToPostgresBytea() throws Exception {
        assertEquals("BYTEA", invokeMapColumnType("RAW", 2000, 0, EtlDbTypeEnum.POSTGRESQL),
            "Oracle RAW -> PostgreSQL BYTEA");
    }

    /**
     * Oracle LONG RAW -> MySQL BLOB
     */
    @Test
    void testMapTypeLongRawToMySqlblob() throws Exception {
        assertEquals("BLOB", invokeMapColumnType("LONG RAW", 0, 0, EtlDbTypeEnum.MYSQL),
            "Oracle LONG RAW -> MySQL BLOB");
    }

    /**
     * 达梦 NUMBER 类型同样适用映射规则
     */
    @Test
    void testMapTypeDamengNumberToMySql() throws Exception {
        assertEquals("DECIMAL(10,2)", invokeMapColumnType("NUMBER", 10, 2, EtlDbTypeEnum.MYSQL),
            "达梦 NUMBER(10,2) -> MySQL DECIMAL(10,2)");
        assertEquals("INT", invokeMapColumnType("NUMBER", 8, 0, EtlDbTypeEnum.MYSQL),
            "达梦 NUMBER(8) -> MySQL INT");
        assertEquals("BIGINT", invokeMapColumnType("NUMBER", 19, 0, EtlDbTypeEnum.MYSQL),
            "达梦 NUMBER(19) -> MySQL BIGINT");
    }

    /**
     * MySQL VARCHAR -> Oracle VARCHAR2（正向映射不受影响）
     */
    @Test
    void testMapTypeMysqlVarcharToOracleVarchar2() throws Exception {
        String result = invokeMapColumnType("VARCHAR", 255, 0, EtlDbTypeEnum.ORACLE);
        assertTrue(result.startsWith("VARCHAR2"), "MySQL VARCHAR -> Oracle VARCHAR2");
    }

    // ==================== splitSqlStatements 测试 ====================

    /**
     * Oracle 一键建表 DDL 脚本应按分号拆分为多条语句，
     * 验证整段脚本一次性执行导致 ORA-00922 的修复（CREATE TABLE + 多条 COMMENT ON）
     */
    @Test
    void testSplitSqlStatementsOracleDdlMultipleStatements() throws Exception {
        String ddl = """
            CREATE TABLE APP_BANNER (
              ID NUMBER(19) NOT NULL,
              TITLE VARCHAR2(100) NOT NULL,
              PLATFORM VARCHAR2(20) DEFAULT 'ALL' NOT NULL,
              PRIMARY KEY (ID)
            );
            COMMENT ON COLUMN APP_BANNER.ID IS 'ID';
            COMMENT ON COLUMN APP_BANNER.TITLE IS '标题';
            COMMENT ON COLUMN APP_BANNER.PLATFORM IS '平台';
            """;
        List<String> statements = invokeSplitSqlStatements(ddl);
        assertEquals(4, statements.size(), "应拆分为 1 条 CREATE TABLE + 3 条 COMMENT ON");
        assertTrue(statements.get(0).startsWith("CREATE TABLE APP_BANNER"),
            "第一条应为 CREATE TABLE 语句且不含末尾分号");
        assertEquals("COMMENT ON COLUMN APP_BANNER.PLATFORM IS '平台'", statements.get(3),
            "末条 COMMENT 语句应不含分号");
        // 单条语句不得再包含语句分隔符
        statements.forEach(s -> assertFalse(s.contains(";"), "拆分后的语句不应包含分号：" + s));
    }

    /**
     * 注释字符串内包含半角分号时不应被误拆（如备注"状态(1:启用;2:禁用)"）
     */
    @Test
    void testSplitSqlStatementsSemicolonInsideString() throws Exception {
        String ddl = "CREATE TABLE T (REMARK VARCHAR2(255));"
            + "COMMENT ON COLUMN T.REMARK IS '状态(1:启用;2:禁用)';";
        List<String> statements = invokeSplitSqlStatements(ddl);
        assertEquals(2, statements.size(), "字符串内的分号不应被拆分");
        assertEquals("COMMENT ON COLUMN T.REMARK IS '状态(1:启用;2:禁用)'", statements.get(1));
    }

    /**
     * 单引号转义（''）场景：含转义引号的注释应完整保留
     */
    @Test
    void testSplitSqlStatementsEscapedQuote() throws Exception {
        String ddl = "COMMENT ON COLUMN T.REMARK IS 'It''s ok; good';";
        List<String> statements = invokeSplitSqlStatements(ddl);
        assertEquals(1, statements.size(), "转义引号内的分号不应被拆分");
        assertEquals("COMMENT ON COLUMN T.REMARK IS 'It''s ok; good'", statements.get(0));
    }

    // ==================== formatDefaultValue 测试 ====================

    /**
     * 达梦/Oracle 日期时间函数与字符串字面量默认值：未加引号的 SYSDATE 原样输出，已带引号的保持字符串语义
     */
    @Test
    void testFormatDefaultValue() throws Exception {
        assertEquals("SYSDATE", invokeFormatDefaultValue("SYSDATE", "TIMESTAMP"),
            "达梦 SYSDATE 应原样输出，不得被当成字符串");
        assertEquals("SYSTIMESTAMP", invokeFormatDefaultValue("SYSTIMESTAMP", "TIMESTAMP"),
            "SYSTIMESTAMP 应原样输出");
        assertEquals("LOCALTIMESTAMP", invokeFormatDefaultValue("LOCALTIMESTAMP", "TIMESTAMP"),
            "LOCALTIMESTAMP 应原样输出");
        assertEquals("'SYSDATE'", invokeFormatDefaultValue("'SYSDATE'", "TIMESTAMP"),
            "已带单引号的 'SYSDATE' 必须保持字符串字面量语义");
        assertEquals("'0'", invokeFormatDefaultValue("'0'", "VARCHAR2"),
            "字符串列的 '0' 默认值应保持带引号");
        assertEquals("'I'", invokeFormatDefaultValue("'I'", "VARCHAR"),
            "字符串列的 'I' 默认值应保持带引号");
        assertEquals("CURRENT_TIMESTAMP",
            invokeFormatDefaultValue("CURRENT_TIMESTAMP", "TIMESTAMP"),
            "CURRENT_TIMESTAMP 保持不变");
        assertEquals("NOW()", invokeFormatDefaultValue("NOW()", "DATETIME"), "NOW() 保持不变");
        assertEquals("0", invokeFormatDefaultValue("'0'", "NUMBER"),
            "数值列默认值若驱动返回带引号形式，应去掉外层引号");
        assertEquals("0", invokeFormatDefaultValue("'0'", "BIGINT"),
            "数值列带引号默认值应去引号输出");
        assertEquals("'It''s'", invokeFormatDefaultValue("It's", "VARCHAR2"),
            "未识别表达式按字符串字面量加引号并转义内部单引号");
    }

    // ==================== buildDdl 测试 ====================

    /**
     * 达梦目标库 EMPLOY_JOB_FAIRS 现场 fixture：默认值、NUMBER 精度、主键命名与 TIMESTAMP 精度
     */
    @Test
    void testBuildDdlDamengEmployJobFairs() throws Exception {
        List<Map<String, Object>> columns = List
            .of(column("ID", "NUMBER", 19, 0, false, null),
                column("NUMBER_OF_APPLICANTS", "NUMBER", 6, 0, false, "0"),
                column("CREATE_TIME", "TIMESTAMP", 26, 0, true, "SYSDATE"),
                column("DATA_UP_TIME", "TIMESTAMP", 26, 6, true, null),
                column("PUBLICATION_STATUS", "VARCHAR2", 4, 0, true, "'0'"),
                column("DATA_UP_STATUS", "VARCHAR", 50, 0, true, "'I'"));
        String ddl = invokeBuildDdl("EMPLOY_JOB_FAIRS", columns, new LinkedHashSet<>(List.of("ID")),
            EtlDbTypeEnum.DAMENG);
        assertTrue(ddl.contains("CREATE_TIME TIMESTAMP DEFAULT SYSDATE"),
            "CREATE_TIME 默认值应为 SYSDATE 函数而非字符串：" + ddl);
        assertFalse(ddl.contains("DEFAULT 'SYSDATE'"), "不得出现 DEFAULT 'SYSDATE'：" + ddl);
        assertTrue(ddl.contains("ID NUMBER(19,0) NOT NULL"), "ID 应保留 NUMBER(19,0)：" + ddl);
        assertTrue(ddl.contains("NUMBER_OF_APPLICANTS NUMBER(6,0) DEFAULT 0 NOT NULL"),
            "NUMBER_OF_APPLICANTS 应保留 NUMBER(6,0) 且默认值不带引号：" + ddl);
        assertTrue(ddl.contains("DATA_UP_TIME TIMESTAMP(6)"),
            "DATA_UP_TIME 应保留 TIMESTAMP(6)：" + ddl);
        assertTrue(ddl.contains("PUBLICATION_STATUS VARCHAR2(4) DEFAULT '0'"),
            "PUBLICATION_STATUS 默认值 '0' 应保持带引号：" + ddl);
        assertTrue(ddl.contains("DATA_UP_STATUS VARCHAR2(50) DEFAULT 'I'"),
            "DATA_UP_STATUS 默认值 'I' 应保持带引号：" + ddl);
        assertTrue(ddl.contains("CONSTRAINT PK_EMPLOY_JOB_FAIRS PRIMARY KEY (ID)"),
            "主键约束应命名为 PK_<TABLE>：" + ddl);
    }

    /**
     * 主键约束按目标库规则命名：大小写、特殊字符清洗与标识符最大长度截断，超长追加短哈希
     */
    @Test
    void testBuildDdlPrimaryKeyConstraintNaming() throws Exception {
        String damengDdl = invokeBuildDdl("EMPLOY_JOB_FAIRS", List
            .of(column("ID", "NUMBER", 19, 0, false, null),
                column("NAME", "VARCHAR", 10, 0, true, null)),
            new LinkedHashSet<>(List.of("ID")), EtlDbTypeEnum.DAMENG);
        assertTrue(damengDdl.contains("CONSTRAINT PK_EMPLOY_JOB_FAIRS PRIMARY KEY (ID)"),
            "达梦主键约束名应清洗并转大写，且合法表名不得追加哈希：" + damengDdl);
        assertTrue(pkName("EMPLOY_JOB_FAIRS", EtlDbTypeEnum.DAMENG).equals("PK_EMPLOY_JOB_FAIRS"),
            "EMPLOY_JOB_FAIRS 主键约束名应保持 PK_EMPLOY_JOB_FAIRS");

        String longTable = "T".repeat(130);
        assertEquals(128, pkName(longTable, EtlDbTypeEnum.DAMENG).length());
        // 长度边界：恰好 128（PK_ + 125 合法字符）不追加哈希，129 才截断并追加短哈希
        assertEquals("PK_" + "A".repeat(125), pkName("A".repeat(125), EtlDbTypeEnum.DAMENG));
        assertEquals(128, pkName("A".repeat(126), EtlDbTypeEnum.DAMENG).length());
        assertTrue(pkName("A".repeat(126), EtlDbTypeEnum.DAMENG).matches("PK_A+_[0-9a-f]{8}"));
        String damengLongDdl = invokeBuildDdl(longTable,
            List.of(column("ID", "NUMBER", 19, 0, false, null)),
            new LinkedHashSet<>(List.of("ID")), EtlDbTypeEnum.DAMENG);
        assertPkLengthAndHash(damengLongDdl, 128);
        String mysqlLongDdl = invokeBuildDdl(longTable,
            List.of(column("ID", "NUMBER", 19, 0, false, null)),
            new LinkedHashSet<>(List.of("ID")), EtlDbTypeEnum.MYSQL);
        assertPkLengthAndHash(mysqlLongDdl, 64);
        String oracleLongDdl = invokeBuildDdl(longTable,
            List.of(column("ID", "NUMBER", 19, 0, false, null)),
            new LinkedHashSet<>(List.of("ID")), EtlDbTypeEnum.ORACLE);
        assertPkLengthAndHash(oracleLongDdl, 30);
        String pgLongDdl = invokeBuildDdl(longTable,
            List.of(column("ID", "NUMBER", 19, 0, false, null)),
            new LinkedHashSet<>(List.of("ID")), EtlDbTypeEnum.POSTGRESQL);
        assertPkLengthAndHash(pgLongDdl, 63);
    }

    /**
     * 主键约束名清洗不可逆时追加短哈希：清洗后同名的表不得撞名，未发生清洗的表不追加哈希
     */
    @Test
    void testBuildDdlPrimaryKeyConstraintNameNoCollision() throws Exception {
        for (EtlDbTypeEnum dbType : List.of(EtlDbTypeEnum.DAMENG, EtlDbTypeEnum.ORACLE,
            EtlDbTypeEnum.MYSQL, EtlDbTypeEnum.POSTGRESQL)) {
            String chineseA = pkName("缴费流水表", dbType);
            String chineseB = pkName("退款流水表", dbType);
            assertFalse(chineseA.equals(chineseB),
                "清洗后同名的中文表名主键约束名不得撞名：" + dbType + " -> " + chineseA + " / "
                    + chineseB);
            String hyphen = pkName("my-table", dbType);
            String underscore = pkName("my_table", dbType);
            assertFalse(hyphen.equals(underscore),
                "my-table 与 my_table 主键约束名不得撞名：" + dbType + " -> " + hyphen + " / "
                    + underscore);
            String dot = pkName("my.table", dbType);
            String space = pkName("my table", dbType);
            assertFalse(dot.equals(space),
                "my.table 与 my table 主键约束名不得撞名：" + dbType + " -> " + dot + " / " + space);
            assertFalse(hyphen.equals(dot),
                "my-table 与 my.table 主键约束名不得撞名：" + dbType + " -> " + hyphen + " / " + dot);
        }

        // buildDdl 端到端：两张清洗后同名的表生成的 DDL 约束名不同
        String chineseDdlA = invokeBuildDdl("缴费流水表",
            List.of(column("ID", "NUMBER", 19, 0, false, null)),
            new LinkedHashSet<>(List.of("ID")), EtlDbTypeEnum.DAMENG);
        String chineseDdlB = invokeBuildDdl("退款流水表",
            List.of(column("ID", "NUMBER", 19, 0, false, null)),
            new LinkedHashSet<>(List.of("ID")), EtlDbTypeEnum.DAMENG);
        String pkA = extractPkName(chineseDdlA);
        String pkB = extractPkName(chineseDdlB);
        assertTrue(pkA != null && pkA.startsWith("PK_") && pkB != null && pkB.startsWith("PK_"),
            "中文表名主键约束应带 PK_ 前缀：" + chineseDdlA + " / " + chineseDdlB);
        assertFalse(pkA.equals(pkB), "两个中文表名主键约束名不得相同：" + pkA + " / " + pkB);
    }

    /**
     * 主键约束名长度不得超过上限，超长或清洗时追加 8 位十六进制短哈希
     */
    @Test
    void testBuildDdlPrimaryKeyConstraintNameHashBoundary() throws Exception {
        // 未超长但含非法字符（如中文、连字符）时也已追加短哈希
        String chineseName = pkName("缴费流水表", EtlDbTypeEnum.DAMENG);
        assertTrue(chineseName.matches("PK_.*_[0-9a-f]{8}"),
            "清洗导致原名变化应追加短哈希：" + chineseName);
        // 恰好在长度上限的合法表名不得追加哈希（上限本身不触发截断）
        String exactMaxTable = "A".repeat(125);
        assertEquals("PK_" + exactMaxTable, pkName(exactMaxTable, EtlDbTypeEnum.DAMENG),
            "恰好等于长度上限的合法表名不应截断或追加哈希");
        // 截断边界：合计 129 长度才触发达梦 128 上限
        String overMaxTable = "A".repeat(126);
        String overMaxName = pkName(overMaxTable, EtlDbTypeEnum.DAMENG);
        assertEquals(128, overMaxName.length(), "超长达梦约束名应截断到 128：" + overMaxName);
        assertTrue(overMaxName.matches("PK_A+_[0-9a-f]{8}"),
            "超长达梦约束名应以短哈希结尾：" + overMaxName);
        // 中英文混用且恰好达到上限（含清洗字符）时仍满足长度与哈希
        String mixed = "表".repeat(60) + "A".repeat(44);
        String mixedName = pkName(mixed, EtlDbTypeEnum.DAMENG);
        assertTrue(mixedName.length() <= 128, "达梦约束名不得超过 128：" + mixedName);
        assertTrue(mixedName.matches("PK_.+_[0-9a-f]{8}"), "清洗后的约束名应带短哈希：" + mixedName);
        // Oracle 上限 30，原表名 28 字符（含一个连字符）清洗后 31 长度，应截断并带哈希
        String oracleEdge = "A".repeat(27) + "-";
        String oracleEdgeName = pkName(oracleEdge, EtlDbTypeEnum.ORACLE);
        assertEquals(30, oracleEdgeName.length(), "Oracle 约束名长度应恰为 30：" + oracleEdgeName);
        assertTrue(oracleEdgeName.matches("PK_A+_[0-9a-f]{8}"),
            "Oracle 清洗后超长约束名应以短哈希结尾：" + oracleEdgeName);
    }

    /**
     * SQLServer 现有行内 PRIMARY KEY 行为保持不变
     */
    @Test
    void testBuildDdlSqlServerInlinePrimaryKeyUnchanged() throws Exception {
        String ddl = invokeBuildDdl("EMPLOY_JOB_FAIRS", List
            .of(column("ID", "NUMBER", 19, 0, false, null),
                column("NAME", "VARCHAR", 10, 0, true, null)),
            new LinkedHashSet<>(List.of("ID")), EtlDbTypeEnum.SQLSERVER);
        assertTrue(ddl.contains("ID BIGINT NOT NULL PRIMARY KEY"), "SQLServer 应保持行内主键：" + ddl);
        assertFalse(ddl.contains("CONSTRAINT PK_"), "SQLServer 不应出现表级 CONSTRAINT：" + ddl);
        assertFalse(ddl.contains("PRIMARY KEY (ID)"), "SQLServer 不应出现表级 PRIMARY KEY：" + ddl);
    }

    // ==================== 反射辅助方法 ====================

    private String invokeFormatDefaultValue(String defaultValue, String typeName) throws Exception {
        Method method = EtlDataSourceServiceImpl.class
            .getDeclaredMethod("formatDefaultValue", String.class, String.class);
        method.setAccessible(true);
        return (String) method.invoke(service, defaultValue, typeName);
    }

    @SuppressWarnings("unchecked")
    private String invokeBuildDdl(String tableName,
        List<Map<String, Object>> columns,
        Set<String> primaryKeys,
        EtlDbTypeEnum dbType) throws Exception {
        Method method = EtlDataSourceServiceImpl.class
            .getDeclaredMethod("buildDdl", String.class, List.class, Set.class,
                EtlDbTypeEnum.class);
        method.setAccessible(true);
        return (String) method
            .invoke(service, tableName, new ArrayList<>(columns), new LinkedHashSet<>(primaryKeys),
                dbType);
    }

    private Map<String, Object> column(String columnName,
        String typeName,
        int columnSize,
        int decimalDigits,
        boolean nullable,
        String defaultValue) {
        Map<String, Object> col = new LinkedHashMap<>();
        col.put("columnName", columnName);
        col.put("dataType", 0);
        col.put("typeName", typeName);
        col.put("columnSize", columnSize);
        col.put("decimalDigits", decimalDigits);
        col.put("nullable", nullable);
        col.put("remarks", null);
        col.put("defaultValue", defaultValue);
        col.put("autoIncrement", false);
        return col;
    }

    private String pkName(String tableName, EtlDbTypeEnum dbType) throws Exception {
        Method method = EtlDataSourceServiceImpl.class
            .getDeclaredMethod("buildPkConstraintName", String.class, EtlDbTypeEnum.class);
        method.setAccessible(true);
        return (String) method.invoke(service, tableName, dbType);
    }

    private void assertPkLengthAndHash(String ddl, int maxLength) {
        String pkName = extractPkName(ddl);
        assertTrue(pkName != null && pkName.length() == maxLength,
            "主键约束名应截断至 " + maxLength + "：" + pkName);
        assertTrue(pkName.matches(".*_[0-9a-f]{8}$"), "超长主键约束名应追加 8 位短哈希：" + pkName);
        String prefix = pkName.substring(0, pkName.length() - 9);
        assertTrue(prefix.equals(prefix.toUpperCase()) || prefix.equals(prefix.toLowerCase()),
            "主键约束名前缀应满足目标库大小写规则：" + pkName);
    }

    private String extractPkName(String ddl) {
        int start = ddl.indexOf("CONSTRAINT ");
        if (start < 0) {
            return null;
        }
        int end = ddl.indexOf(" PRIMARY KEY", start);
        return end < 0 ? null : ddl.substring(start + "CONSTRAINT ".length(), end);
    }

    private String invokeQuoteIdentifier(String identifier, EtlDbTypeEnum dbType) throws Exception {
        Method method = EtlDataSourceServiceImpl.class
            .getDeclaredMethod("quoteIdentifier", String.class, EtlDbTypeEnum.class);
        method.setAccessible(true);
        return (String) method.invoke(service, identifier, dbType);
    }

    private String invokeMapColumnType(String typeName,
        int columnSize,
        int decimalDigits,
        EtlDbTypeEnum dbType) throws Exception {
        Method method = EtlDataSourceServiceImpl.class
            .getDeclaredMethod("mapColumnType", String.class, int.class, int.class,
                EtlDbTypeEnum.class);
        method.setAccessible(true);
        return (String) method.invoke(service, typeName, columnSize, decimalDigits, dbType);
    }

    @SuppressWarnings("unchecked")
    private List<String> invokeSplitSqlStatements(String sql) throws Exception {
        Method method = EtlDataSourceServiceImpl.class
            .getDeclaredMethod("splitSqlStatements", String.class);
        method.setAccessible(true);
        return (List<String>) method.invoke(service, sql);
    }
}

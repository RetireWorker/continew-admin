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
import java.util.List;

/**
 * DDL 生成功能验证测试
 *
 * <p>
 * 通过反射调用私有方法 quoteIdentifier 和 mapColumnType，
 * 验证从 Oracle/达梦到 MySQL/PostgreSQL 的标识符大小写和类型映射。
 * </p>
 *
 * @author continew
 * @since 2026/7/29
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
     * Oracle NUMBER(p) -> Oracle/达梦目标保持 NUMBER(p)
     */
    @Test
    void testMapTypeNumberToOracleKeepsNumber() throws Exception {
        assertEquals("NUMBER(10)", invokeMapColumnType("NUMBER", 10, 0, EtlDbTypeEnum.ORACLE),
            "Oracle NUMBER(10) -> Oracle 目标保持 NUMBER(10)");
        assertEquals("NUMBER(10,2)", invokeMapColumnType("NUMBER", 10, 2, EtlDbTypeEnum.DAMENG),
            "达梦 NUMBER(10,2) -> 达梦目标保持 NUMBER(10,2)");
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

    // ==================== 反射辅助方法 ====================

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

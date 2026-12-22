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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import top.continew.admin.etl.config.EtlPluginProperties;
import top.continew.admin.etl.enums.EtlDbTypeEnum;
import top.continew.admin.etl.mapper.EtlDataSourceMapper;
import top.continew.admin.etl.mapper.EtlJobMapper;
import top.continew.admin.etl.mapper.EtlSqlHistoryMapper;
import top.continew.admin.etl.model.entity.EtlDataSourceDO;
import top.continew.admin.etl.model.resp.SqlExecuteResult;
import top.continew.admin.etl.model.resp.SqlQueryResult;
import top.continew.admin.etl.service.impl.EtlDataSourceServiceImpl;
import top.continew.starter.core.exception.BadRequestException;

import java.lang.reflect.Field;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * ETL SQL 执行防护测试
 *
 * <p>
 * 覆盖：查询语句类型与资源上限（maxRows/超时）、多语句拆分与条数上限、危险语句显式开关、
 * 列名解析越权防护、表名白名单校验。
 * </p>
 *
 * @author wyf
 * @since 5.0.0
 */
class SqlExecutionGuardTest {

    private static final Long DATASOURCE_ID = 1L;

    private EtlDataSourceServiceImpl service;
    private EtlPluginProperties properties;

    @BeforeEach
    void setUp() {
        properties = new EtlPluginProperties();
        service =
            new EtlDataSourceServiceImpl(mock(EtlSqlHistoryMapper.class), mock(EtlJobMapper.class),
                properties);
        EtlDataSourceMapper dataSourceMapper = mock(EtlDataSourceMapper.class);
        when(dataSourceMapper.selectById(DATASOURCE_ID)).thenReturn(dataSource());
        injectBaseMapper(service, dataSourceMapper);
    }

    // ==================== executeQuery 防护 ====================

    /**
     * 查询接口仅允许 SELECT，DML 与多语句均应在建连前被拒绝
     */
    @Test
    void testExecuteQueryNonSelectRejected() {
        BadRequestException deleteErr = assertThrows(BadRequestException.class,
            () -> service.executeQuery(DATASOURCE_ID, "DELETE FROM t"));
        assertTrue(deleteErr.getMessage().contains("仅支持 SELECT"), deleteErr.getMessage());

        BadRequestException multiErr = assertThrows(BadRequestException.class,
            () -> service.executeQuery(DATASOURCE_ID, "SELECT 1; DROP TABLE t;"));
        assertTrue(multiErr.getMessage().contains("仅支持单条语句"), multiErr.getMessage());
    }

    /**
     * 查询应设置 maxRows（多取一行用于探测截断）与超时时间，并在超限时明确标记截断
     */
    @Test
    void testExecuteQueryAppliesLimitsAndReportsTruncation() throws Exception {
        properties.getQuery().setMaxRows(3);
        properties.getQuery().setTimeoutSeconds(30);

        Connection conn = mock(Connection.class);
        Statement stmt = mock(Statement.class);
        ResultSet rs = mock(ResultSet.class);
        ResultSetMetaData metaData = mock(ResultSetMetaData.class);
        when(conn.createStatement()).thenReturn(stmt);
        when(stmt.executeQuery(anyString())).thenReturn(rs);
        when(rs.getMetaData()).thenReturn(metaData);
        when(metaData.getColumnCount()).thenReturn(1);
        when(metaData.getColumnLabel(1)).thenReturn("id");
        // 4 行数据（maxRows=3，多取的第 4 行用于判断截断）
        when(rs.next()).thenReturn(true, true, true, true, false);
        when(rs.getObject(1)).thenReturn(1);

        try (MockedStatic<DriverManager> driverManager = mockStatic(DriverManager.class)) {
            driverManager
                .when(() -> DriverManager.getConnection(anyString(), anyString(), anyString()))
                .thenReturn(conn);
            SqlQueryResult result = service.executeQuery(DATASOURCE_ID, "SELECT id FROM t");
            assertEquals(3, result.getRows().size(), "应仅返回前 3 行");
            assertTrue(Boolean.TRUE.equals(result.getTruncated()), "超过上限时应标记为已截断");
            assertTrue(result.getMessage().contains("结果已截断"), result.getMessage());
        }
        verify(stmt).setMaxRows(4);
        verify(stmt).setQueryTimeout(30);
    }

    // ==================== executeSql 防护 ====================

    /**
     * 字符串字面量内的分号不应被拆分，按引号感知方式得到两条语句
     */
    @Test
    void testExecuteSqlSemicolonInsideStringNotSplit() throws Exception {
        try (MockedStatic<DriverManager> driverManager = mockStatic(DriverManager.class)) {
            List<String> executed = new ArrayList<>();
            mockStatement(driverManager, executed, null);
            service.executeSql(DATASOURCE_ID, "UPDATE t SET r='a;b'; INSERT INTO t VALUES ('x;y');",
                false);
            assertEquals(2, executed.size(), "字符串内的分号不应产生额外语句");
            assertEquals("UPDATE t SET r='a;b'", executed.get(0));
            assertEquals("INSERT INTO t VALUES ('x;y')", executed.get(1));
        }
    }

    /**
     * 批量执行应与查询一致设置 Statement 查询超时，避免失控 DDL/DML 长时间占用连接
     */
    @Test
    void testExecuteSqlAppliesQueryTimeout() throws Exception {
        properties.getQuery().setTimeoutSeconds(15);
        try (MockedStatic<DriverManager> driverManager = mockStatic(DriverManager.class)) {
            List<String> executed = new ArrayList<>();
            Statement stmt = mockStatement(driverManager, executed, null);
            service.executeSql(DATASOURCE_ID, "UPDATE t SET a=1; INSERT INTO t VALUES (1)", false);
            assertEquals(2, executed.size());
            verify(stmt).setQueryTimeout(15);
        }
    }

    /**
     * DROP/TRUNCATE 默认拒绝，显式 allowDangerous=true 才执行
     */
    @Test
    void testExecuteSqlDangerousStatementRequiresOptIn() throws Exception {
        BadRequestException dropErr = assertThrows(BadRequestException.class,
            () -> service.executeSql(DATASOURCE_ID, "DROP TABLE t", false));
        assertTrue(dropErr.getMessage().contains("allowDangerous"), dropErr.getMessage());

        BadRequestException truncateErr = assertThrows(BadRequestException.class,
            () -> service.executeSql(DATASOURCE_ID, "TRUNCATE TABLE t", false));
        assertTrue(truncateErr.getMessage().contains("allowDangerous"), truncateErr.getMessage());

        try (MockedStatic<DriverManager> driverManager = mockStatic(DriverManager.class)) {
            List<String> executed = new ArrayList<>();
            mockStatement(driverManager, executed, null);
            SqlExecuteResult result = service.executeSql(DATASOURCE_ID, "DROP TABLE t", true);
            assertEquals(List.of("DROP TABLE t"), executed);
            assertEquals(1, result.getAffectedRows());
        }
    }

    /**
     * 不受支持的语句类型（非白名单、非危险语句）应拒绝
     */
    @Test
    void testExecuteSqlUnsupportedTypeRejected() {
        BadRequestException err = assertThrows(BadRequestException.class,
            () -> service.executeSql(DATASOURCE_ID, "GRANT ALL ON *.* TO 'x'@'%'", false));
        assertTrue(err.getMessage().contains("不受支持"), err.getMessage());
    }

    /**
     * 脚本条数超过配置上限时整体拒绝，避免一次提交超大脚本
     */
    @Test
    void testExecuteSqlExceedsStatementLimitRejected() {
        properties.getExecute().setMaxStatements(2);
        BadRequestException err = assertThrows(BadRequestException.class, () -> service
            .executeSql(DATASOURCE_ID, "UPDATE t SET a=1; UPDATE t SET a=2; UPDATE t SET a=3",
                false));
        assertTrue(err.getMessage().contains("单次最多执行 2 条"), err.getMessage());
    }

    /**
     * 中途失败时应报告失败序号与已提交条数，不声称原子执行
     */
    @Test
    void testExecuteSqlFailureReportsIndexAndCommittedCount() throws Exception {
        try (MockedStatic<DriverManager> driverManager = mockStatic(DriverManager.class)) {
            List<String> executed = new ArrayList<>();
            mockStatement(driverManager, executed, 2);
            BadRequestException err = assertThrows(BadRequestException.class,
                () -> service.executeSql(DATASOURCE_ID, "UPDATE t SET a=1; UPDATE t SET a=2",
                    false));
            assertTrue(err.getMessage().contains("第 2 条 SQL 执行失败"), err.getMessage());
            assertTrue(err.getMessage().contains("前 1 条已提交"), err.getMessage());
        }
    }

    // ==================== listSqlColumns 越权防护 ====================

    /**
     * 列名解析仅为列表权限接口，非只读语句与多语句必须拒绝
     */
    @Test
    void testListSqlColumnsNonReadOnlyRejected() {
        BadRequestException deleteErr = assertThrows(BadRequestException.class,
            () -> service.listSqlColumns(DATASOURCE_ID, "DELETE FROM t"));
        assertTrue(deleteErr.getMessage().contains("仅支持 SELECT/EXPLAIN"), deleteErr.getMessage());

        BadRequestException multiErr = assertThrows(BadRequestException.class,
            () -> service.listSqlColumns(DATASOURCE_ID, "SELECT 1; SELECT 2"));
        assertTrue(multiErr.getMessage().contains("仅支持单条语句"), multiErr.getMessage());
    }

    /**
     * SELECT 解析只读元数据，绝不调用 execute
     */
    @Test
    void testListSqlColumnsSelectDoesNotExecute() throws Exception {
        Connection conn = mock(Connection.class);
        PreparedStatement stmt = mock(PreparedStatement.class);
        ResultSetMetaData metaData = mock(ResultSetMetaData.class);
        when(conn.prepareStatement(anyString())).thenReturn(stmt);
        when(stmt.getMetaData()).thenReturn(metaData);
        when(metaData.getColumnCount()).thenReturn(2);
        when(metaData.getColumnLabel(1)).thenReturn("id");
        when(metaData.getColumnLabel(2)).thenReturn("name");

        try (MockedStatic<DriverManager> driverManager = mockStatic(DriverManager.class)) {
            driverManager
                .when(() -> DriverManager.getConnection(anyString(), anyString(), anyString()))
                .thenReturn(conn);
            List<String> columns = service.listSqlColumns(DATASOURCE_ID, "SELECT id, name FROM t");
            assertEquals(List.of("id", "name"), columns);
        }
        verify(stmt, never()).execute();
        verify(stmt, never()).executeQuery(anyString());
    }

    /**
     * 驱动未返回元数据时返回空列表，不得退化为执行语句
     */
    @Test
    void testListSqlColumnsNoMetadataReturnsEmptyWithoutExecuting() throws Exception {
        Connection conn = mock(Connection.class);
        PreparedStatement stmt = mock(PreparedStatement.class);
        when(conn.prepareStatement(anyString())).thenReturn(stmt);
        when(stmt.getMetaData()).thenReturn(null);

        try (MockedStatic<DriverManager> driverManager = mockStatic(DriverManager.class)) {
            driverManager
                .when(() -> DriverManager.getConnection(anyString(), anyString(), anyString()))
                .thenReturn(conn);
            assertTrue(service.listSqlColumns(DATASOURCE_ID, "SELECT * FROM t").isEmpty());
        }
        verify(stmt, never()).execute();
    }

    // ==================== 表名校验 ====================

    /**
     * DDL 生成与一键建表的表名来源于路径参数，必须经过白名单校验
     */
    @Test
    void testDdlInvalidTableNameRejected() {
        BadRequestException genErr = assertThrows(BadRequestException.class,
            () -> service.generateDdl(DATASOURCE_ID, "t; DROP TABLE x"));
        assertTrue(genErr.getMessage().contains("表名不合法"), genErr.getMessage());

        BadRequestException execErr = assertThrows(BadRequestException.class,
            () -> service.executeDdl(DATASOURCE_ID, "t; DROP TABLE x", DATASOURCE_ID));
        assertTrue(execErr.getMessage().contains("表名不合法"), execErr.getMessage());
    }

    // ==================== 辅助方法 ====================

    private EtlDataSourceDO dataSource() {
        EtlDataSourceDO dataSource = new EtlDataSourceDO();
        dataSource.setId(DATASOURCE_ID);
        dataSource.setName("test-ds");
        dataSource.setDbType(EtlDbTypeEnum.MYSQL);
        dataSource.setJdbcUrl("jdbc:mysql://127.0.0.1:3306/test");
        dataSource.setDatabaseName("test");
        dataSource.setUsername("root");
        dataSource.setPassword("pwd");
        return dataSource;
    }

    /**
     * 构造 Statement 并绑定到 DriverManager 静态 mock
     *
     * @param driverManager DriverManager 静态 mock
     * @param executed      成功执行的语句收集列表
     * @param failAt        失败序号（从 1 开始），为 null 时不制造失败
     * @return Statement mock
     */
    private Statement mockStatement(MockedStatic<DriverManager> driverManager,
        List<String> executed,
        Integer failAt) throws SQLException {
        Connection conn = mock(Connection.class);
        Statement stmt = mock(Statement.class);
        AtomicInteger calls = new AtomicInteger();
        when(conn.createStatement()).thenReturn(stmt);
        when(stmt.executeUpdate(anyString())).thenAnswer(invocation -> {
            int call = calls.incrementAndGet();
            if (failAt != null && call == failAt) {
                throw new SQLException("boom");
            }
            executed.add(invocation.getArgument(0));
            return 1;
        });
        driverManager.when(() -> DriverManager.getConnection(anyString(), anyString(), anyString()))
            .thenReturn(conn);
        return stmt;
    }

    /**
     * 反射注入父类 BaseServiceImpl 的 baseMapper
     *
     * @param target 目标服务
     * @param mapper Mapper 桩
     */
    private static void injectBaseMapper(EtlDataSourceServiceImpl target,
        EtlDataSourceMapper mapper) {
        Class<?> type = target.getClass();
        while (type != null) {
            try {
                Field field = type.getDeclaredField("baseMapper");
                field.setAccessible(true);
                field.set(target, mapper);
                return;
            } catch (NoSuchFieldException e) {
                type = type.getSuperclass();
            } catch (IllegalAccessException e) {
                throw new IllegalStateException("注入 baseMapper 失败", e);
            }
        }
        throw new IllegalStateException("未找到 baseMapper 字段");
    }
}

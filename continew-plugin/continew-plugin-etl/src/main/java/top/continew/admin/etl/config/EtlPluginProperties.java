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

package top.continew.admin.etl.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * ETL 插件配置属性
 *
 * @author continew
 * @since 2026/7/21
 */
@Data
@ConfigurationProperties(prefix = "continew.plugin.etl")
public class EtlPluginProperties {

    /**
     * 是否启用 ETL 插件
     */
    private boolean enabled = true;

    /**
     * SeaTunnel 引擎配置
     */
    private Engine engine = new Engine();

    /**
     * 调度桥接配置
     */
    private Schedule schedule = new Schedule();

    /**
     * 连接器缓存配置
     */
    private ConnectorCache connectorCache = new ConnectorCache();

    /**
     * CDC 配置
     */
    private Cdc cdc = new Cdc();

    /**
     * 告警通知配置
     */
    private Alert alert = new Alert();

    /**
     * 实例历史清理配置
     */
    private Cleanup cleanup = new Cleanup();

    /**
     * 引擎回调配置
     */
    private Callback callback = new Callback();

    /**
     * 实例生命周期兜底配置
     */
    private Lifecycle lifecycle = new Lifecycle();

    /**
     * SQL 查询防护配置
     */
    private Query query = new Query();

    /**
     * SQL 执行防护配置
     */
    private Execute execute = new Execute();

    /**
     * SeaTunnel 引擎配置项
     */
    @Data
    public static class Engine {

        /**
         * 引擎基础地址
         */
        private String baseUrl = "http://127.0.0.1:8080";

        /**
         * 提交任务接口
         */
        private String submitPath = "/submit-job";

        /**
         * 查询任务信息接口
         */
        private String jobInfoPath = "/job-info/{jobId}";

        /**
         * 停止任务接口
         */
        private String stopPath = "/stop-job";

        /**
         * 查询连接器规则接口
         */
        private String optionRulesPath = "/option-rules";

        /**
         * 最大重试次数
         */
        private Integer maxRetry = 1;
    }

    /**
     * 调度桥接配置项
     */
    @Data
    public static class Schedule {

        /**
         * 默认任务组
         */
        private String groupName = "continew-admin";

        /**
         * 默认执行器名称
         */
        private String executorInfo = "etlJobExecutor";
    }

    /**
     * 连接器规则缓存配置项
     */
    @Data
    public static class ConnectorCache {

        /**
         * 缓存有效期（小时），默认 24 小时
         */
        private Integer ttlHours = 24;
    }

    /**
     * CDC 配置项
     * <p>
     * 用于动态分配 MySQL-CDC 的 server-id，避免多表 CDC 或多任务并行时 server-id 冲突
     * 导致 binlog 订阅被踢（与 Canal/Flink CDC/Debezium 等工具的 server-id 冲突）。
     * </p>
     */
    @Data
    public static class Cdc {

        /**
         * server-id 自动分配起始值
         * <p>
         * 单表 CDC：用户未显式配置时使用此值；多表 CDC：按 起始值 + 序号 自动分配不重复 ID。
         * 建议配置为避开 MySQL 已有从库及 Canal/Flink CDC 等工具占用的 server-id 范围。
         * </p>
         */
        private Long serverIdStart = 5400L;
    }

    /**
     * 告警通知配置项
     * <p>
     * 任务实例进入终态（成功/失败）时，通过系统消息（MessageService + WebSocket）通知相关人员。
     * 默认仅在失败时通知，避免成功通知打扰；接收人未配置时通知任务创建者。
     * </p>
     */
    @Data
    public static class Alert {

        /**
         * 是否启用任务告警通知
         */
        private boolean enabled = true;

        /**
         * 是否启用成功通知（默认关闭，仅失败时通知）
         */
        private boolean successNotification = false;

        /**
         * 通知接收人（用户 ID，多个以英文逗号分隔）
         * <p>
         * 留空时使用任务创建者作为接收人；配置后覆盖创建者（便于运维统一接收）。
         * </p>
         */
        private String recipients;
    }

    /**
     * 实例历史清理配置项
     * <p>
     * 运行实例表（etl_job_instance）随执行次数增长，需按保留策略定期清理终态实例，
     * 避免表与日志无限膨胀。仅清理终态（成功/失败/停止/取消）实例，运行中实例永不清理。
     * </p>
     */
    @Data
    public static class Cleanup {

        /**
         * 是否启用实例历史自动清理
         */
        private boolean enabled = true;

        /**
         * 终态实例保留天数（超过该天数的终态实例将被自动清理），默认 30 天
         */
        private Integer retentionDays = 30;

        /**
         * 自动清理执行时间（Quartz 风格 Cron，默认每天 04:00）
         */
        private String cron = "0 0 4 * * ?";
    }

    /**
     * 引擎回调配置项
     * <p>
     * SeaTunnel 当前以轮询获取状态为主，回调端点属于预留能力，默认关闭：未配置 token 时拒绝所有回调请求。
     * 启用时需在引擎侧配置请求头 {@code X-ETL-Callback-Token}，取值与本配置一致。
     * </p>
     */
    @Data
    public static class Callback {

        /**
         * 回调鉴权 token
         * <p>
         * 为空时回调端点一律返回 403，不因未配置而放行。
         * </p>
         */
        private String token;
    }

    /**
     * 实例生命周期兜底配置项
     * <p>
     * 用于关闭状态机的永久卡死路径：停止中实例长时间未结束转为已停止；
     * 运行中/提交中实例长时间没有任何状态进展转为失败。
     * </p>
     */
    @Data
    public static class Lifecycle {

        /**
         * 停止中实例的超时阈值（分钟），超过后置为已停止并告警
         */
        private Integer stopTimeoutMinutes = 10;

        /**
         * 失联实例的判定时长（小时），运行中/提交中实例超过该时长无状态进展时置为失败
         */
        private Integer lostTimeoutHours = 24;
    }

    /**
     * SQL 查询防护配置项
     */
    @Data
    public static class Query {

        /**
         * 单次查询最大返回行数，超出部分截断并明确提示，默认 5000 行
         */
        private Integer maxRows = 5000;

        /**
         * 单次查询超时时间（秒），超时终止执行，默认 30 秒
         */
        private Integer timeoutSeconds = 30;
    }

    /**
     * SQL 执行防护配置项
     */
    @Data
    public static class Execute {

        /**
         * 单次提交的 SQL 脚本最大语句条数，超出则拒绝执行，默认 100 条
         */
        private Integer maxStatements = 100;
    }
}

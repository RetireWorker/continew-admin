-- liquibase formatted sql

-- changeset 小熊:1 context:plugin-etl
-- comment 初始化 ETL 插件数据表

CREATE TABLE IF NOT EXISTS etl_datasource (
    id              bigserial                 PRIMARY KEY,
    name            varchar(100)  NOT NULL,
    code            varchar(64)   NOT NULL,
    db_type         varchar(32)   NOT NULL,
    host            varchar(128)  NOT NULL,
    port            int           NOT NULL,
    database_name    varchar(128)  NOT NULL,
    schema_name      varchar(128),
    jdbc_url         varchar(512)  NOT NULL,
    username        varchar(128)  NOT NULL,
    password        varchar(512)  NOT NULL,
    driver_class_name varchar(256),
    ext_config_json  text,
    status          varchar(10)   NOT NULL DEFAULT '1',
    remark          varchar(500),
    tenant_id        bigint,
    create_user      bigint        NOT NULL,
    create_time      timestamp     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_user      bigint,
    update_time      timestamp     DEFAULT CURRENT_TIMESTAMP,
    deleted         bigint        NOT NULL DEFAULT 0
);
COMMENT ON COLUMN etl_datasource.id IS 'ID';
COMMENT ON COLUMN etl_datasource.name IS '数据源名称';
COMMENT ON COLUMN etl_datasource.code IS '数据源编码，唯一';
COMMENT ON COLUMN etl_datasource.db_type IS '数据库类型：oracle/dameng/mysql/postgresql';
COMMENT ON COLUMN etl_datasource.host IS '主机地址';
COMMENT ON COLUMN etl_datasource.port IS '端口';
COMMENT ON COLUMN etl_datasource.database_name IS '数据库名/实例名';
COMMENT ON COLUMN etl_datasource.schema_name IS 'Schema 名称';
COMMENT ON COLUMN etl_datasource.jdbc_url IS 'JDBC URL';
COMMENT ON COLUMN etl_datasource.username IS '用户名';
COMMENT ON COLUMN etl_datasource.password IS '加密后的密码';
COMMENT ON COLUMN etl_datasource.driver_class_name IS '驱动类全限定名';
COMMENT ON COLUMN etl_datasource.ext_config_json IS '扩展配置 JSON';
COMMENT ON COLUMN etl_datasource.status IS '状态（1启用 2禁用）';
COMMENT ON COLUMN etl_datasource.remark IS '备注';
COMMENT ON COLUMN etl_datasource.tenant_id IS '租户 ID';
COMMENT ON COLUMN etl_datasource.create_user IS '创建人';
COMMENT ON COLUMN etl_datasource.create_time IS '创建时间';
COMMENT ON COLUMN etl_datasource.update_user IS '修改人';
COMMENT ON COLUMN etl_datasource.update_time IS '修改时间';
COMMENT ON COLUMN etl_datasource.deleted IS '是否已删除';

CREATE UNIQUE INDEX IF NOT EXISTS uk_code ON etl_datasource(code, tenant_id, deleted);
CREATE INDEX IF NOT EXISTS idx_tenant_id ON etl_datasource(tenant_id);
CREATE INDEX IF NOT EXISTS idx_create_user ON etl_datasource(create_user);
CREATE INDEX IF NOT EXISTS idx_update_user ON etl_datasource(update_user);
CREATE INDEX IF NOT EXISTS idx_deleted ON etl_datasource(deleted);
COMMENT ON TABLE etl_datasource IS 'ETL 数据源配置表';

CREATE TABLE IF NOT EXISTS etl_job (
    id              bigserial                 PRIMARY KEY,
    job_name        varchar(100)  NOT NULL,
    job_code        varchar(64)   NOT NULL,
    job_mode        varchar(32)   NOT NULL,
    source_type     varchar(64)   NOT NULL,
    sink_type       varchar(64)   NOT NULL,
    source_datasource_id     bigint  NOT NULL,
    sink_datasource_id       bigint  NOT NULL,
    category_id     bigint,
    schedule_cron   varchar(128),
    source_connector_config_json text,
    sink_connector_config_json   text,
    multi_table_mapping_json     json,
    transform_config_json      text,
    job_config_json          text          NOT NULL,
    published_config_json     text,
    version_no     int           NOT NULL DEFAULT 0,
    status          varchar(32)   NOT NULL DEFAULT 'DRAFT',
    schedule_status  varchar(32)   DEFAULT 'UNBOUND',
    schedule_job_id       bigint,
    last_engine_job_id      varchar(64),
    incremental_config_json    text,
    sync_type       varchar(32)   DEFAULT 'TABLE',
    sync_mode       varchar(32)   DEFAULT 'FULL',
    source_table    varchar(128),
    source_sql      text,
    sink_table      varchar(128),
    field_mapping_json   text,
    incremental_column   varchar(64),
    incremental_mode     varchar(32),
    tenant_id        bigint,
    remark          varchar(500),
    create_user      bigint        NOT NULL,
    create_time      timestamp     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_user      bigint,
    update_time      timestamp     DEFAULT CURRENT_TIMESTAMP,
    deleted         bigint        NOT NULL DEFAULT 0
);
COMMENT ON COLUMN etl_job.id IS 'ID';
COMMENT ON COLUMN etl_job.job_name IS '任务名称';
COMMENT ON COLUMN etl_job.job_code IS '任务编码，唯一';
COMMENT ON COLUMN etl_job.job_mode IS '任务模式：BATCH/STREAMING';
COMMENT ON COLUMN etl_job.source_type IS '源连接器类型';
COMMENT ON COLUMN etl_job.sink_type IS '目标连接器类型';
COMMENT ON COLUMN etl_job.source_datasource_id IS '源数据源 ID';
COMMENT ON COLUMN etl_job.sink_datasource_id IS '目标数据源 ID';
COMMENT ON COLUMN etl_job.category_id IS '任务分类 ID';
COMMENT ON COLUMN etl_job.schedule_cron IS '调度 Cron 表达式';
COMMENT ON COLUMN etl_job.source_connector_config_json IS '源连接器参数 JSON';
COMMENT ON COLUMN etl_job.sink_connector_config_json IS '目标连接器参数 JSON';
COMMENT ON COLUMN etl_job.multi_table_mapping_json IS '多表映射配置 JSON（MULTI_TABLE 模式专用）';
COMMENT ON COLUMN etl_job.transform_config_json IS '转换规则配置 JSON';
COMMENT ON COLUMN etl_job.job_config_json IS '任务配置 JSON';
COMMENT ON COLUMN etl_job.published_config_json IS '最近发布配置快照';
COMMENT ON COLUMN etl_job.version_no IS '当前版本号（草稿为 0，首次发布后为 1）';
COMMENT ON COLUMN etl_job.status IS '状态：DRAFT/PUBLISHED/DISABLED';
COMMENT ON COLUMN etl_job.schedule_status IS '调度状态：UNBOUND/ENABLED/DISABLED';
COMMENT ON COLUMN etl_job.schedule_job_id IS '关联调度任务 ID';
COMMENT ON COLUMN etl_job.last_engine_job_id IS '最近一次引擎作业 ID';
COMMENT ON COLUMN etl_job.incremental_config_json IS '增量配置 JSON';
COMMENT ON COLUMN etl_job.sync_type IS '同步类型：TABLE/SQL/VIEW/MULTI_TABLE';
COMMENT ON COLUMN etl_job.sync_mode IS '同步模式：FULL/INCREMENTAL/CUSTOM_SQL';
COMMENT ON COLUMN etl_job.source_table IS '源表名（整表同步/视图同步时使用）';
COMMENT ON COLUMN etl_job.source_sql IS '自定义 SQL（SQL同步/自定义SQL模式时使用）';
COMMENT ON COLUMN etl_job.sink_table IS '目标表名';
COMMENT ON COLUMN etl_job.field_mapping_json IS '字段映射配置 JSON';
COMMENT ON COLUMN etl_job.incremental_column IS '增量字段名';
COMMENT ON COLUMN etl_job.incremental_mode IS '增量模式：TIMESTAMP/AUTO_INCREMENT';
COMMENT ON COLUMN etl_job.tenant_id IS '租户 ID';
COMMENT ON COLUMN etl_job.remark IS '备注';
COMMENT ON COLUMN etl_job.create_user IS '创建人';
COMMENT ON COLUMN etl_job.create_time IS '创建时间';
COMMENT ON COLUMN etl_job.update_user IS '修改人';
COMMENT ON COLUMN etl_job.update_time IS '修改时间';
COMMENT ON COLUMN etl_job.deleted IS '是否已删除';

CREATE UNIQUE INDEX IF NOT EXISTS uk_job_code ON etl_job(job_code, tenant_id, deleted);
CREATE INDEX IF NOT EXISTS idx_schedule_job_id ON etl_job(schedule_job_id);
CREATE INDEX IF NOT EXISTS idx_tenant_id ON etl_job(tenant_id);
CREATE INDEX IF NOT EXISTS idx_create_user ON etl_job(create_user);
CREATE INDEX IF NOT EXISTS idx_update_user ON etl_job(update_user);
CREATE INDEX IF NOT EXISTS idx_deleted ON etl_job(deleted);
COMMENT ON TABLE etl_job IS 'ETL 任务配置表';

CREATE TABLE IF NOT EXISTS etl_job_version (
    id              bigserial                 PRIMARY KEY,
    job_id          bigint        NOT NULL,
    version_no      int           NOT NULL,
    config_snapshot_json  text          NOT NULL,
    rendered_config_json  text          NOT NULL,
    checksum        varchar(64),
    publish_note     varchar(500),
    published_by      bigint,
    published_time    timestamp     DEFAULT CURRENT_TIMESTAMP,
    tenant_id        bigint,
    create_user      bigint        NOT NULL,
    create_time      timestamp     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_user      bigint,
    update_time      timestamp     DEFAULT CURRENT_TIMESTAMP,
    deleted         bigint        NOT NULL DEFAULT 0
);
COMMENT ON COLUMN etl_job_version.id IS 'ID';
COMMENT ON COLUMN etl_job_version.job_id IS 'ETL 任务 ID';
COMMENT ON COLUMN etl_job_version.version_no IS '版本号';
COMMENT ON COLUMN etl_job_version.config_snapshot_json IS '完整配置快照 JSON';
COMMENT ON COLUMN etl_job_version.rendered_config_json IS '渲染后的 SeaTunnel 提交体 JSON';
COMMENT ON COLUMN etl_job_version.checksum IS '配置校验值';
COMMENT ON COLUMN etl_job_version.publish_note IS '发布说明';
COMMENT ON COLUMN etl_job_version.published_by IS '发布人';
COMMENT ON COLUMN etl_job_version.published_time IS '发布时间';
COMMENT ON COLUMN etl_job_version.tenant_id IS '租户 ID';
COMMENT ON COLUMN etl_job_version.create_user IS '创建人';
COMMENT ON COLUMN etl_job_version.create_time IS '创建时间';
COMMENT ON COLUMN etl_job_version.update_user IS '修改人';
COMMENT ON COLUMN etl_job_version.update_time IS '修改时间';
COMMENT ON COLUMN etl_job_version.deleted IS '是否已删除';

CREATE UNIQUE INDEX IF NOT EXISTS uk_job_version ON etl_job_version(job_id, version_no, deleted);
CREATE INDEX IF NOT EXISTS idx_job_id ON etl_job_version(job_id);
CREATE INDEX IF NOT EXISTS idx_tenant_id ON etl_job_version(tenant_id);
CREATE INDEX IF NOT EXISTS idx_deleted ON etl_job_version(deleted);
COMMENT ON TABLE etl_job_version IS 'ETL 任务版本表';

CREATE TABLE IF NOT EXISTS etl_job_instance (
    id              bigserial                 PRIMARY KEY,
    job_id          bigint        NOT NULL,
    job_version_id   bigint,
    engine_job_id    varchar(64),
    trigger_type     varchar(32)   NOT NULL,
    status          varchar(32)   NOT NULL,
    engine_status    varchar(64),
    start_time       timestamp,
    end_time         timestamp,
    duration_ms      bigint,
    source_count     bigint,
    sink_count      bigint,
    retry_count     int          DEFAULT 0,
    metrics_json     text,
    error_message    varchar(2000),
    raw_response_json text,
    tenant_id        bigint,
    create_user      bigint        NOT NULL,
    create_time      timestamp     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_user      bigint,
    update_time      timestamp     DEFAULT CURRENT_TIMESTAMP,
    deleted         bigint        NOT NULL DEFAULT 0
);
COMMENT ON COLUMN etl_job_instance.id IS 'ID';
COMMENT ON COLUMN etl_job_instance.job_id IS 'ETL 任务 ID';
COMMENT ON COLUMN etl_job_instance.job_version_id IS '任务版本 ID';
COMMENT ON COLUMN etl_job_instance.engine_job_id IS 'SeaTunnel 引擎作业 ID';
COMMENT ON COLUMN etl_job_instance.trigger_type IS '触发类型：MANUAL/SCHEDULED/RERUN';
COMMENT ON COLUMN etl_job_instance.status IS '实例状态：PENDING_SUBMIT/SUBMITTING/RUNNING/SUCCESS/FAILED/STOPPING/STOPPED/CANCELED';
COMMENT ON COLUMN etl_job_instance.engine_status IS '引擎原始状态';
COMMENT ON COLUMN etl_job_instance.start_time IS '开始时间';
COMMENT ON COLUMN etl_job_instance.end_time IS '结束时间';
COMMENT ON COLUMN etl_job_instance.duration_ms IS '执行耗时（毫秒）';
COMMENT ON COLUMN etl_job_instance.source_count IS '源读取条数';
COMMENT ON COLUMN etl_job_instance.sink_count IS '目标写入条数';
COMMENT ON COLUMN etl_job_instance.retry_count IS '重试次数';
COMMENT ON COLUMN etl_job_instance.metrics_json IS '指标详情 JSON';
COMMENT ON COLUMN etl_job_instance.error_message IS '错误摘要';
COMMENT ON COLUMN etl_job_instance.raw_response_json IS '引擎原始响应 JSON';
COMMENT ON COLUMN etl_job_instance.tenant_id IS '租户 ID';
COMMENT ON COLUMN etl_job_instance.create_user IS '创建人';
COMMENT ON COLUMN etl_job_instance.create_time IS '创建时间';
COMMENT ON COLUMN etl_job_instance.update_user IS '修改人';
COMMENT ON COLUMN etl_job_instance.update_time IS '修改时间';
COMMENT ON COLUMN etl_job_instance.deleted IS '是否已删除';

CREATE INDEX IF NOT EXISTS idx_job_id ON etl_job_instance(job_id);
CREATE INDEX IF NOT EXISTS idx_job_status ON etl_job_instance(job_id, status);
CREATE INDEX IF NOT EXISTS idx_engine_job_id ON etl_job_instance(engine_job_id);
CREATE INDEX IF NOT EXISTS idx_tenant_id ON etl_job_instance(tenant_id);
CREATE INDEX IF NOT EXISTS idx_create_time ON etl_job_instance(create_time);
CREATE INDEX IF NOT EXISTS idx_deleted ON etl_job_instance(deleted);
COMMENT ON TABLE etl_job_instance IS 'ETL 任务执行实例表';

CREATE TABLE IF NOT EXISTS etl_connector_cache (
    id              bigserial                 PRIMARY KEY,
    plugin_type      varchar(32)   NOT NULL,
    plugin_name      varchar(128)  NOT NULL,
    option_rule_json  text,
    version_tag      varchar(64),
    expire_time      timestamp,
    tenant_id        bigint,
    create_user      bigint,
    create_time      timestamp     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_user      bigint,
    update_time      timestamp     DEFAULT CURRENT_TIMESTAMP,
    deleted         bigint        NOT NULL DEFAULT 0
);
COMMENT ON COLUMN etl_connector_cache.id IS 'ID';
COMMENT ON COLUMN etl_connector_cache.plugin_type IS '连接器类型：source/sink/transform';
COMMENT ON COLUMN etl_connector_cache.plugin_name IS 'SeaTunnel 连接器名称';
COMMENT ON COLUMN etl_connector_cache.option_rule_json IS '连接器选项规则 JSON';
COMMENT ON COLUMN etl_connector_cache.version_tag IS '引擎版本或规则版本标签';
COMMENT ON COLUMN etl_connector_cache.expire_time IS '过期时间';
COMMENT ON COLUMN etl_connector_cache.tenant_id IS '租户 ID';
COMMENT ON COLUMN etl_connector_cache.create_user IS '创建人';
COMMENT ON COLUMN etl_connector_cache.create_time IS '创建时间';
COMMENT ON COLUMN etl_connector_cache.update_user IS '修改人';
COMMENT ON COLUMN etl_connector_cache.update_time IS '修改时间';
COMMENT ON COLUMN etl_connector_cache.deleted IS '是否已删除';

CREATE INDEX IF NOT EXISTS idx_plugin_type ON etl_connector_cache(plugin_type, plugin_name);
CREATE INDEX IF NOT EXISTS idx_tenant_id ON etl_connector_cache(tenant_id);
CREATE INDEX IF NOT EXISTS idx_expire_time ON etl_connector_cache(expire_time);
CREATE INDEX IF NOT EXISTS idx_create_user ON etl_connector_cache(create_user);
CREATE INDEX IF NOT EXISTS idx_update_user ON etl_connector_cache(update_user);
CREATE INDEX IF NOT EXISTS idx_deleted ON etl_connector_cache(deleted);
COMMENT ON TABLE etl_connector_cache IS 'ETL 连接器规则缓存表';

-- changeset etl:add-category-table context:plugin-etl
-- comment 新增 ETL 任务分类表
CREATE TABLE IF NOT EXISTS etl_job_category (
    id          bigserial    PRIMARY KEY,
    name        varchar(64)  NOT NULL,
    code        varchar(64)  NOT NULL,
    sort        int          DEFAULT 0,
    status      int          DEFAULT 1,
    remark      varchar(255),
    create_user bigint,
    create_time timestamp    DEFAULT CURRENT_TIMESTAMP,
    update_user bigint,
    update_time timestamp    DEFAULT CURRENT_TIMESTAMP,
    deleted     bigint       NOT NULL DEFAULT 0,
    tenant_id   bigint       DEFAULT 0
);
COMMENT ON COLUMN etl_job_category.id IS '分类 ID';
COMMENT ON COLUMN etl_job_category.name IS '分类名称';
COMMENT ON COLUMN etl_job_category.code IS '分类编码';
COMMENT ON COLUMN etl_job_category.sort IS '排序';
COMMENT ON COLUMN etl_job_category.status IS '状态（1启用 0禁用）';
COMMENT ON COLUMN etl_job_category.remark IS '备注';
COMMENT ON COLUMN etl_job_category.create_user IS '创建人';
COMMENT ON COLUMN etl_job_category.create_time IS '创建时间';
COMMENT ON COLUMN etl_job_category.update_user IS '修改人';
COMMENT ON COLUMN etl_job_category.update_time IS '修改时间';
COMMENT ON COLUMN etl_job_category.deleted IS '是否已删除（0：否；id：是）';
COMMENT ON COLUMN etl_job_category.tenant_id IS '租户 ID';

CREATE UNIQUE INDEX IF NOT EXISTS uk_etl_job_category_code ON etl_job_category(code, tenant_id, deleted);
CREATE INDEX IF NOT EXISTS idx_deleted ON etl_job_category(deleted);
COMMENT ON TABLE etl_job_category IS 'ETL 任务分类表';

-- changeset etl:add-template-table context:plugin-etl
-- comment 新增 ETL 配置模板表
CREATE TABLE IF NOT EXISTS etl_config_template (
    id            bigserial    PRIMARY KEY,
    name          varchar(100) NOT NULL,
    code          varchar(64)  NOT NULL,
    source_type   varchar(32),
    sink_type     varchar(32),
    description   varchar(500),
    config_json   text         NOT NULL,
    placeholders  text,
    sort          int          DEFAULT 0,
    status        int          DEFAULT 1,
    create_user   bigint,
    create_time   timestamp    DEFAULT CURRENT_TIMESTAMP,
    update_user   bigint,
    update_time   timestamp    DEFAULT CURRENT_TIMESTAMP,
    deleted       bigint       NOT NULL DEFAULT 0,
    tenant_id     bigint       DEFAULT 0
);
COMMENT ON COLUMN etl_config_template.id IS '模板 ID';
COMMENT ON COLUMN etl_config_template.name IS '模板名称';
COMMENT ON COLUMN etl_config_template.code IS '模板编码';
COMMENT ON COLUMN etl_config_template.source_type IS '源连接器类型';
COMMENT ON COLUMN etl_config_template.sink_type IS '目标连接器类型';
COMMENT ON COLUMN etl_config_template.description IS '模板描述';
COMMENT ON COLUMN etl_config_template.config_json IS '模板配置 JSON（含占位符）';
COMMENT ON COLUMN etl_config_template.placeholders IS '占位符说明 JSON';
COMMENT ON COLUMN etl_config_template.sort IS '排序';
COMMENT ON COLUMN etl_config_template.status IS '状态（1启用 0禁用）';
COMMENT ON COLUMN etl_config_template.deleted IS '是否已删除（0：否；id：是）';

CREATE UNIQUE INDEX IF NOT EXISTS uk_etl_config_template_code ON etl_config_template(code, tenant_id, deleted);
CREATE INDEX IF NOT EXISTS idx_deleted ON etl_config_template(deleted);
COMMENT ON TABLE etl_config_template IS 'ETL 配置模板表';

-- changeset 小熊:3 context:plugin-etl
-- comment 初始化 ETL 菜单与按钮权限
INSERT INTO sys_menu
(id, title, parent_id, type, path, name, component, redirect, icon, is_external, is_cache, is_hidden, permission, sort, status, create_user, create_time) VALUES
(13000, 'ETL 管理', 0, 1, '/etl', 'Etl', 'Layout', '/etl/datasource', 'swap', false, false, false, NULL, 13, 1, 1, NOW()),
(13010, '数据源管理', 13000, 2, '/etl/datasource', 'EtlDataSource', 'etl/datasource/index', NULL, 'storage', false, false, false, NULL, 1, 1, 1, NOW()),
(13011, '列表', 13010, 3, NULL, NULL, NULL, NULL, NULL, false, false, false, 'etl:datasource:list', 1, 1, 1, NOW()),
(13012, '详情', 13010, 3, NULL, NULL, NULL, NULL, NULL, false, false, false, 'etl:datasource:get', 2, 1, 1, NOW()),
(13013, '新增', 13010, 3, NULL, NULL, NULL, NULL, NULL, false, false, false, 'etl:datasource:create', 3, 1, 1, NOW()),
(13014, '修改', 13010, 3, NULL, NULL, NULL, NULL, NULL, false, false, false, 'etl:datasource:update', 4, 1, 1, NOW()),
(13015, '删除', 13010, 3, NULL, NULL, NULL, NULL, NULL, false, false, false, 'etl:datasource:delete', 5, 1, 1, NOW()),
(13016, '测试连接', 13010, 3, NULL, NULL, NULL, NULL, NULL, false, false, false, 'etl:datasource:test', 6, 1, 1, NOW()),
(13017, '启停', 13010, 3, NULL, NULL, NULL, NULL, NULL, false, false, false, 'etl:datasource:status', 7, 1, 1, NOW()),

(13020, 'ETL 任务', 13000, 2, '/etl/job', 'EtlJob', 'etl/job/index', NULL, 'sync', false, false, false, NULL, 2, 1, 1, NOW()),
(13021, '列表', 13020, 3, NULL, NULL, NULL, NULL, NULL, false, false, false, 'etl:job:list', 1, 1, 1, NOW()),
(13022, '详情', 13020, 3, NULL, NULL, NULL, NULL, NULL, false, false, false, 'etl:job:get', 2, 1, 1, NOW()),
(13023, '新增', 13020, 3, NULL, NULL, NULL, NULL, NULL, false, false, false, 'etl:job:create', 3, 1, 1, NOW()),
(13024, '修改', 13020, 3, NULL, NULL, NULL, NULL, NULL, false, false, false, 'etl:job:update', 4, 1, 1, NOW()),
(13025, '删除', 13020, 3, NULL, NULL, NULL, NULL, NULL, false, false, false, 'etl:job:delete', 5, 1, 1, NOW()),
(13026, '发布', 13020, 3, NULL, NULL, NULL, NULL, NULL, false, false, false, 'etl:job:publish', 6, 1, 1, NOW()),
(13027, '立即执行', 13020, 3, NULL, NULL, NULL, NULL, NULL, false, false, false, 'etl:job:trigger', 7, 1, 1, NOW()),
(13028, '绑定调度', 13020, 3, NULL, NULL, NULL, NULL, NULL, false, false, false, 'etl:job:schedule', 8, 1, 1, NOW()),
(13029, '复制', 13020, 3, NULL, NULL, NULL, NULL, NULL, false, false, false, 'etl:job:copy', 9, 1, 1, NOW()),

(13030, '运行实例', 13000, 2, '/etl/instance', 'EtlInstance', 'etl/instance/index', NULL, 'list', false, false, false, NULL, 3, 1, 1, NOW()),
(13031, '列表', 13030, 3, NULL, NULL, NULL, NULL, NULL, false, false, false, 'etl:instance:list', 1, 1, 1, NOW()),
(13032, '详情', 13030, 3, NULL, NULL, NULL, NULL, NULL, false, false, false, 'etl:instance:get', 2, 1, 1, NOW()),
(13033, '停止', 13030, 3, NULL, NULL, NULL, NULL, NULL, false, false, false, 'etl:instance:stop', 3, 1, 1, NOW()),
(13034, '重跑', 13030, 3, NULL, NULL, NULL, NULL, NULL, false, false, false, 'etl:instance:rerun', 4, 1, 1, NOW()),

(13040, '分类管理', 13000, 2, '/etl/category', 'EtlJobCategory', 'etl/category/index', NULL, 'tag', false, false, false, NULL, 4, 1, 1, NOW()),
(13041, '列表', 13040, 3, NULL, NULL, NULL, NULL, NULL, false, false, false, 'etl:category:list', 1, 1, 1, NOW()),
(13042, '详情', 13040, 3, NULL, NULL, NULL, NULL, NULL, false, false, false, 'etl:category:get', 2, 1, 1, NOW()),
(13043, '新增', 13040, 3, NULL, NULL, NULL, NULL, NULL, false, false, false, 'etl:category:create', 3, 1, 1, NOW()),
(13044, '修改', 13040, 3, NULL, NULL, NULL, NULL, NULL, false, false, false, 'etl:category:update', 4, 1, 1, NOW()),
(13045, '删除', 13040, 3, NULL, NULL, NULL, NULL, NULL, false, false, false, 'etl:category:delete', 5, 1, 1, NOW()),

(13050, '同步统计', 13000, 2, '/etl/statistics', 'EtlStatistics', 'etl/statistics/index', NULL, 'insert-chart', false, false, false, NULL, 5, 1, 1, NOW()),
(13051, '列表', 13050, 3, NULL, NULL, NULL, NULL, NULL, false, false, false, 'etl:instance:list', 1, 1, 1, NOW()),

(13060, '配置模板', 13000, 2, '/etl/config-template', 'EtlConfigTemplate', 'etl/config-template/index', NULL, 'tool', false, false, false, NULL, 6, 1, 1, NOW()),
(13061, '列表', 13060, 3, NULL, NULL, NULL, NULL, NULL, false, false, false, 'etl:template:list', 1, 1, 1, NOW()),
(13062, '详情', 13060, 3, NULL, NULL, NULL, NULL, NULL, false, false, false, 'etl:template:get', 2, 1, 1, NOW()),
(13063, '新增', 13060, 3, NULL, NULL, NULL, NULL, NULL, false, false, false, 'etl:template:create', 3, 1, 1, NOW()),
(13064, '修改', 13060, 3, NULL, NULL, NULL, NULL, NULL, false, false, false, 'etl:template:update', 4, 1, 1, NOW()),
(13065, '删除', 13060, 3, NULL, NULL, NULL, NULL, NULL, false, false, false, 'etl:template:delete', 5, 1, 1, NOW());

INSERT INTO sys_role_menu (role_id, menu_id) VALUES
(1, 13040), (1, 13041), (1, 13042), (1, 13043), (1, 13044), (1, 13045),
(1, 13060), (1, 13061), (1, 13062), (1, 13063), (1, 13064), (1, 13065);

-- 注：按钮权限已通过 sys_menu 的 permission 字段初始化（13011~13034），无需单独 sys_permission 表
-- 注：多租户权限数据变更统一由 plugin_tenant.sql 在租户套餐启用时补充，此处仅初始化系统权限

-- changeset etl:add-template-sync-fields context:plugin-etl
-- comment 配置模板表新增同步类型和同步模式字段
ALTER TABLE etl_config_template ADD COLUMN IF NOT EXISTS sync_type varchar(32) DEFAULT NULL;
ALTER TABLE etl_config_template ADD COLUMN IF NOT EXISTS sync_mode varchar(32) DEFAULT NULL;
COMMENT ON COLUMN etl_config_template.sync_type IS '同步类型：TABLE/SQL/MULTI_TABLE';
COMMENT ON COLUMN etl_config_template.sync_mode IS '同步模式：FULL/INCREMENTAL/CDC/CUSTOM_SQL';

-- changeset etl:reimport-templates context:plugin-etl
-- comment 按同步类型和模式重新导入配置模板
DELETE FROM etl_config_template WHERE tenant_id = 0;

INSERT INTO etl_config_template (name, code, source_type, sink_type, sync_type, sync_mode, description, config_json, sort, status, create_user, create_time)
VALUES
-- ===== TABLE + FULL =====
('MySQL 整表全量同步', 'mysql_table_full', 'Jdbc', 'Jdbc', 'TABLE', 'FULL', 'MySQL 整表全量同步到目标数据库（先清空目标表再写入）',
'{"env":{"execution.parallelism":2,"job.mode":"BATCH"},"source":[{"plugin_name":"Jdbc","plugin_output":"source_table","url":"jdbc:mysql://${sourceHost}:${sourcePort}/${sourceDatabase}","driver":"${sourceDriver}","username":"${sourceUsername}","password":"${sourcePassword}","query":"SELECT * FROM ${sourceTable}"}],"sink":[{"plugin_name":"Jdbc","plugin_input":"source_table","url":"jdbc:mysql://${sinkHost}:${sinkPort}/${sinkDatabase}","driver":"${sinkDriver}","username":"${sinkUsername}","password":"${sinkPassword}","database":"${sinkDatabase}","table":"${sinkTable}","generate_sink_sql":true,"is_truncate_table":true}]}',
1, 1, 1, NOW()),
('Oracle 整表全量同步', 'oracle_table_full', 'Jdbc', 'Jdbc', 'TABLE', 'FULL', 'Oracle 整表全量同步到目标数据库',
'{"env":{"execution.parallelism":2,"job.mode":"BATCH"},"source":[{"plugin_name":"Jdbc","plugin_output":"source_table","url":"jdbc:oracle:thin:@//${sourceHost}:${sourcePort}/${sourceDatabase}","driver":"${sourceDriver}","username":"${sourceUsername}","password":"${sourcePassword}","query":"SELECT * FROM ${sourceTable}"}],"sink":[{"plugin_name":"Jdbc","plugin_input":"source_table","url":"jdbc:mysql://${sinkHost}:${sinkPort}/${sinkDatabase}","driver":"${sinkDriver}","username":"${sinkUsername}","password":"${sinkPassword}","database":"${sinkDatabase}","table":"${sinkTable}","generate_sink_sql":true,"is_truncate_table":true}]}',
2, 1, 1, NOW()),
('PostgreSQL 整表全量同步', 'pg_table_full', 'Jdbc', 'Jdbc', 'TABLE', 'FULL', 'PostgreSQL 整表全量同步到目标数据库',
'{"env":{"execution.parallelism":2,"job.mode":"BATCH"},"source":[{"plugin_name":"Jdbc","plugin_output":"source_table","url":"jdbc:postgresql://${sourceHost}:${sourcePort}/${sourceDatabase}","driver":"${sourceDriver}","username":"${sourceUsername}","password":"${sourcePassword}","query":"SELECT * FROM ${sourceTable}"}],"sink":[{"plugin_name":"Jdbc","plugin_input":"source_table","url":"jdbc:mysql://${sinkHost}:${sinkPort}/${sinkDatabase}","driver":"${sinkDriver}","username":"${sinkUsername}","password":"${sinkPassword}","database":"${sinkDatabase}","table":"${sinkTable}","generate_sink_sql":true,"is_truncate_table":true}]}',
3, 1, 1, NOW()),
-- ===== TABLE + INCREMENTAL =====
('MySQL 整表增量同步', 'mysql_table_incremental', 'Jdbc', 'Jdbc', 'TABLE', 'INCREMENTAL', 'MySQL 整表增量同步（按时间戳字段增量拉取）',
'{"env":{"execution.parallelism":2,"job.mode":"BATCH"},"source":[{"plugin_name":"Jdbc","plugin_output":"source_table","url":"jdbc:mysql://${sourceHost}:${sourcePort}/${sourceDatabase}","driver":"${sourceDriver}","username":"${sourceUsername}","password":"${sourcePassword}","query":"SELECT * FROM ${sourceTable} WHERE ${incrementalColumn} >= ''${incrementalStartValue}''"}],"sink":[{"plugin_name":"Jdbc","plugin_input":"source_table","url":"jdbc:mysql://${sinkHost}:${sinkPort}/${sinkDatabase}","driver":"${sinkDriver}","username":"${sinkUsername}","password":"${sinkPassword}","database":"${sinkDatabase}","table":"${sinkTable}","generate_sink_sql":true}]}',
4, 1, 1, NOW()),
-- ===== SQL + FULL =====
('MySQL SQL全量同步', 'mysql_sql_full', 'Jdbc', 'Jdbc', 'SQL', 'FULL', '通过自定义SQL查询全量同步到目标表',
'{"env":{"execution.parallelism":2,"job.mode":"BATCH"},"source":[{"plugin_name":"Jdbc","plugin_output":"source_table","url":"jdbc:mysql://${sourceHost}:${sourcePort}/${sourceDatabase}","driver":"${sourceDriver}","username":"${sourceUsername}","password":"${sourcePassword}","query":"${sourceSql}"}],"sink":[{"plugin_name":"Jdbc","plugin_input":"source_table","url":"jdbc:mysql://${sinkHost}:${sinkPort}/${sinkDatabase}","driver":"${sinkDriver}","username":"${sinkUsername}","password":"${sinkPassword}","database":"${sinkDatabase}","table":"${sinkTable}","generate_sink_sql":true,"is_truncate_table":true}]}',
5, 1, 1, NOW()),
-- ===== TABLE + CDC =====
('MySQL CDC到MySQL', 'mysql_cdc_to_mysql', 'MySQL-CDC', 'Jdbc', 'TABLE', 'CDC', 'MySQL CDC实时同步到目标MySQL（流模式）',
'{"env":{"execution.parallelism":2,"job.mode":"STREAMING"},"source":[{"plugin_name":"MySQL-CDC","plugin_output":"cdc_table","hostname":"${sourceHost}","port":${sourcePort},"username":"${sourceUsername}","password":"${sourcePassword}","database-names":["${sourceDatabase}"],"table-names":["${sourceDatabase}.${sourceTable}"]}],"sink":[{"plugin_name":"Jdbc","plugin_input":"cdc_table","url":"jdbc:mysql://${sinkHost}:${sinkPort}/${sinkDatabase}","driver":"${sinkDriver}","username":"${sinkUsername}","password":"${sinkPassword}","database":"${sinkDatabase}","table":"${sinkTable}","generate_sink_sql":true}]}',
6, 1, 1, NOW()),
('MySQL CDC到Kafka', 'mysql_cdc_to_kafka', 'MySQL-CDC', 'Kafka', 'TABLE', 'CDC', 'MySQL CDC实时同步到Kafka',
'{"env":{"execution.parallelism":2,"job.mode":"STREAMING"},"source":[{"plugin_name":"MySQL-CDC","plugin_output":"cdc_table","hostname":"${sourceHost}","port":${sourcePort},"username":"${sourceUsername}","password":"${sourcePassword}","database-names":["${sourceDatabase}"],"table-names":["${sourceDatabase}.${sourceTable}"]}],"sink":[{"plugin_name":"Kafka","plugin_input":"cdc_table","topic":"${kafkaTopic}","bootstrap.servers":"${kafkaBrokers}","format":"json"}]}',
7, 1, 1, NOW()),
('Oracle CDC到Kafka', 'oracle_cdc_to_kafka', 'Oracle-CDC', 'Kafka', 'TABLE', 'CDC', 'Oracle CDC实时同步到Kafka',
'{"env":{"execution.parallelism":2,"job.mode":"STREAMING"},"source":[{"plugin_name":"Oracle-CDC","plugin_output":"cdc_table","hostname":"${sourceHost}","port":${sourcePort},"username":"${sourceUsername}","password":"${sourcePassword}","database-names":["${sourceDatabase}"],"table-names":["${sourceDatabase}.${sourceTable}"]}],"sink":[{"plugin_name":"Kafka","plugin_input":"cdc_table","topic":"${kafkaTopic}","bootstrap.servers":"${kafkaBrokers}","format":"json"}]}',
8, 1, 1, NOW()),
('PostgreSQL CDC到Kafka', 'pg_cdc_to_kafka', 'Postgres-CDC', 'Kafka', 'TABLE', 'CDC', 'PostgreSQL CDC实时同步到Kafka',
'{"env":{"execution.parallelism":2,"job.mode":"STREAMING"},"source":[{"plugin_name":"Postgres-CDC","plugin_output":"cdc_table","hostname":"${sourceHost}","port":${sourcePort},"username":"${sourceUsername}","password":"${sourcePassword}","database-names":["${sourceDatabase}"],"table-names":["${sourceDatabase}.${sourceTable}"]}],"sink":[{"plugin_name":"Kafka","plugin_input":"cdc_table","topic":"${kafkaTopic}","bootstrap.servers":"${kafkaBrokers}","format":"json"}]}',
9, 1, 1, NOW()),
-- ===== MULTI_TABLE + FULL =====
('MySQL 多表全量同步', 'mysql_multi_table_full', 'Jdbc', 'Jdbc', 'MULTI_TABLE', 'FULL', 'MySQL 多表全量同步到目标数据库',
'{"env":{"execution.parallelism":2,"job.mode":"BATCH"},"source":[{"plugin_name":"Jdbc","plugin_output":"source_table","url":"jdbc:mysql://${sourceHost}:${sourcePort}/${sourceDatabase}","driver":"${sourceDriver}","username":"${sourceUsername}","password":"${sourcePassword}","table_list":["${sourceTable}"]}],"sink":[{"plugin_name":"Jdbc","plugin_input":"source_table","url":"jdbc:mysql://${sinkHost}:${sinkPort}/${sinkDatabase}","driver":"${sinkDriver}","username":"${sinkUsername}","password":"${sinkPassword}","database":"${sinkDatabase}","table":"${sinkTable}","generate_sink_sql":true,"is_truncate_table":true}]}',
10, 1, 1, NOW()),
-- ===== CUSTOM_SQL =====
('自定义SQL同步', 'custom_sql_template', NULL, NULL, NULL, 'CUSTOM_SQL', '完全自定义SeaTunnel配置，平台不渲染',
'{"env":{"execution.parallelism":2,"job.mode":"BATCH"},"source":[{"plugin_name":"Jdbc","plugin_output":"source_table","url":"jdbc:mysql://${sourceHost}:${sourcePort}/${sourceDatabase}","driver":"${sourceDriver}","username":"${sourceUsername}","password":"${sourcePassword}","query":"SELECT 1"}],"sink":[{"plugin_name":"Console","plugin_input":"source_table"}]}',
11, 1, 1, NOW());

-- changeset etl:fix-config-template-permission context:plugin-etl
-- comment 修正配置模板菜单权限标识，与 CRUD 框架自动生成的 etl:config-template:* 对齐
UPDATE sys_menu SET permission = 'etl:config-template:list'   WHERE id = 13061;
UPDATE sys_menu SET permission = 'etl:config-template:get'    WHERE id = 13062;
UPDATE sys_menu SET permission = 'etl:config-template:create' WHERE id = 13063;
UPDATE sys_menu SET permission = 'etl:config-template:update' WHERE id = 13064;
UPDATE sys_menu SET permission = 'etl:config-template:delete' WHERE id = 13065;

-- changeset etl:upsert-feature context:plugin-etl
-- comment ETL 任务表新增目标表主键字段，支持插入更新（UPSERT）模式
ALTER TABLE etl_job ADD COLUMN IF NOT EXISTS sink_primary_keys varchar(200) DEFAULT NULL;
COMMENT ON COLUMN etl_job.sink_primary_keys IS '目标表主键/唯一键（逗号分隔，用于 upsert 模式）';

-- changeset etl:sql-history-table context:plugin-etl
-- comment 新建 ETL SQL 执行历史表
CREATE TABLE IF NOT EXISTS etl_sql_history (
    id              BIGSERIAL    PRIMARY KEY,
    datasource_id   BIGINT       NOT NULL,
    datasource_name VARCHAR(100) NOT NULL,
    sql_content     TEXT         NOT NULL,
    sql_type        VARCHAR(20)  NOT NULL,
    status          SMALLINT     NOT NULL DEFAULT 1,
    affected_rows   INTEGER      NOT NULL DEFAULT 0,
    error_message   TEXT,
    cost_ms         BIGINT       NOT NULL DEFAULT 0,
    tenant_id       BIGINT,
    create_user     BIGINT,
    create_time     TIMESTAMP    NOT NULL DEFAULT NOW(),
    update_user     BIGINT,
    update_time     TIMESTAMP,
    deleted         SMALLINT     NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_etl_sql_history_datasource_id ON etl_sql_history(datasource_id);
CREATE INDEX IF NOT EXISTS idx_etl_sql_history_create_time ON etl_sql_history(create_time);
COMMENT ON TABLE etl_sql_history IS 'ETL SQL 执行历史';
COMMENT ON COLUMN etl_sql_history.datasource_id IS '数据源 ID';
COMMENT ON COLUMN etl_sql_history.datasource_name IS '数据源名称（冗余）';
COMMENT ON COLUMN etl_sql_history.sql_content IS 'SQL 内容';
COMMENT ON COLUMN etl_sql_history.sql_type IS 'SQL 类型';
COMMENT ON COLUMN etl_sql_history.status IS '执行状态（1：成功；2：失败）';
COMMENT ON COLUMN etl_sql_history.affected_rows IS '影响行数';
COMMENT ON COLUMN etl_sql_history.error_message IS '错误信息';
COMMENT ON COLUMN etl_sql_history.cost_ms IS '执行耗时（毫秒）';

-- changeset etl:sql-console-menu context:plugin-etl
-- comment 新增 SQL 工作台和执行历史菜单
INSERT INTO sys_menu (id, title, parent_id, type, path, name, component, icon, is_external, is_cache, is_hidden, permission, sort, status, create_user, create_time) VALUES
(13070, 'SQL 工作台', 13000, 2, '/etl/sql-console', 'EtlSqlConsole', 'etl/sql-console/index', 'file-sql', false, false, false, NULL, 7, 1, 1, NOW()),
(13071, '执行 SQL', 13070, 3, NULL, NULL, NULL, NULL, false, false, false, 'etl:datasource:execute', 1, 1, 1, NOW()),
(13072, '查询数据', 13070, 3, NULL, NULL, NULL, NULL, false, false, false, 'etl:datasource:query', 2, 1, 1, NOW()),
(13080, '执行历史', 13000, 2, '/etl/sql-history', 'EtlSqlHistory', 'etl/sql-history/index', 'code-block', false, false, false, NULL, 8, 1, 1, NOW()),
(13081, '列表', 13080, 3, NULL, NULL, NULL, NULL, false, false, false, 'etl:sql-history:list', 1, 1, 1, NOW()),
(13082, '详情', 13080, 3, NULL, NULL, NULL, NULL, false, false, false, 'etl:sql-history:get', 2, 1, 1, NOW()),
(13083, '删除', 13080, 3, NULL, NULL, NULL, NULL, false, false, false, 'etl:sql-history:delete', 3, 1, 1, NOW())
ON CONFLICT (id) DO NOTHING;

INSERT INTO sys_role_menu (role_id, menu_id) VALUES
(1, 13070), (1, 13071), (1, 13072), (1, 13080), (1, 13081), (1, 13082), (1, 13083)
ON CONFLICT DO NOTHING;

-- changeset etl:rename-and-reorder-menus context:plugin-etl
-- comment 重命名菜单（数据源管理->数据源，元数据浏览->元数据）并调整菜单顺序
UPDATE sys_menu SET title = '数据源'   WHERE id = 13010;
UPDATE sys_menu SET title = '元数据'   WHERE id = 13090;
UPDATE sys_menu SET sort = 1 WHERE id = 13010;
UPDATE sys_menu SET sort = 2 WHERE id = 13090;
UPDATE sys_menu SET sort = 3 WHERE id = 13040;
UPDATE sys_menu SET sort = 4 WHERE id = 13020;
UPDATE sys_menu SET sort = 5 WHERE id = 13030;
UPDATE sys_menu SET sort = 6 WHERE id = 13060;
UPDATE sys_menu SET sort = 7 WHERE id = 13050;
UPDATE sys_menu SET sort = 8 WHERE id = 13070;
UPDATE sys_menu SET sort = 9 WHERE id = 13080;

-- changeset etl:drop-sync-type-column context:plugin-etl
-- comment 移除 etl_job 和 etl_config_template 表的 sync_type 列（同步类型改为字段推断，不再需要独立列）
-- preConditions onFail:MARK_RAN
-- precondition-sql-check expectedResult:1 SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = current_schema() AND table_name = 'etl_job' AND column_name = 'sync_type';
ALTER TABLE etl_job DROP COLUMN IF EXISTS sync_type;
-- preConditions onFail:MARK_RAN
-- precondition-sql-check expectedResult:1 SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = current_schema() AND table_name = 'etl_config_template' AND column_name = 'sync_type';
ALTER TABLE etl_config_template DROP COLUMN IF EXISTS sync_type;

-- changeset etl:incremental-start-value context:plugin-etl
-- comment ETL 任务表新增增量起始值和上次同步位点字段，支持增量同步自动记录断点
ALTER TABLE etl_job ADD COLUMN IF NOT EXISTS incremental_start_value varchar(100) DEFAULT NULL;
COMMENT ON COLUMN etl_job.incremental_start_value IS '增量起始值（用户指定首次同步起点）';
ALTER TABLE etl_job ADD COLUMN IF NOT EXISTS last_incremental_value varchar(100) DEFAULT NULL;
COMMENT ON COLUMN etl_job.last_incremental_value IS '上次同步位点值（系统自动回写）';

-- changeset etl:incremental-window context:plugin-etl
-- comment ETL 任务表新增增量时间窗口字段，回退避免数据延迟遗漏
ALTER TABLE etl_job ADD COLUMN IF NOT EXISTS incremental_window_seconds int DEFAULT 60;
COMMENT ON COLUMN etl_job.incremental_window_seconds IS '增量同步时间窗口（秒），回退避免数据延迟遗漏';

-- changeset etl:fix-sql-history-deleted-type context:plugin-etl
-- comment 修正 etl_sql_history 表的 deleted 列类型为 bigint，与项目其他表保持一致
ALTER TABLE etl_sql_history ALTER COLUMN deleted TYPE bigint;
ALTER TABLE etl_sql_history ALTER COLUMN deleted SET NOT NULL;
ALTER TABLE etl_sql_history ALTER COLUMN deleted SET DEFAULT 0;
COMMENT ON COLUMN etl_sql_history.deleted IS '是否已删除（0：否；id：是）';

-- changeset etl:truncate-sink-table context:plugin-etl
-- comment ETL 任务表新增目标表数据处理模式字段，FULL/CUSTOM_SQL 模式用户可控制清空/追加/插入前清理
ALTER TABLE etl_job ADD COLUMN IF NOT EXISTS data_save_mode varchar(50) DEFAULT 'DROP_DATA';
COMMENT ON COLUMN etl_job.data_save_mode IS '目标表数据处理模式：DROP_DATA(清空)/APPEND_DATA(追加)/CLEAN_BEFORE_INSERT(插入前清理)，默认 DROP_DATA';

-- changeset etl:dag-designer context:plugin-etl
-- comment ETL 任务表新增 DAG 画布字段，支持拖拽式可视化设计
ALTER TABLE etl_job ADD COLUMN IF NOT EXISTS dag_json text DEFAULT NULL;
COMMENT ON COLUMN etl_job.dag_json IS 'DAG 画布结构 JSON（拖拽式编辑器专用）';
ALTER TABLE etl_job ADD COLUMN IF NOT EXISTS editor_mode varchar(20) DEFAULT 'WIZARD';
COMMENT ON COLUMN etl_job.editor_mode IS '编辑器模式：WIZARD(向导)/DAG(拖拽)';

-- changeset etl:write-mode context:plugin-etl
-- comment ETL 任务表新增写入方式字段，与同步模式（读取方式）解耦
ALTER TABLE etl_job ADD COLUMN IF NOT EXISTS write_mode varchar(32) DEFAULT 'TRUNCATE_INSERT';
COMMENT ON COLUMN etl_job.write_mode IS '写入方式：INSERT(追加)/UPSERT(更新或插入)/TRUNCATE_INSERT(清空后插入)';
-- 数据迁移：syncMode=UPSERT 的任务迁移为 syncMode=FULL + writeMode=UPSERT
UPDATE etl_job SET write_mode = 'UPSERT', sync_mode = 'FULL' WHERE sync_mode = 'UPSERT';
-- syncMode=INCREMENTAL 的任务默认追加写入
UPDATE etl_job SET write_mode = 'INSERT' WHERE sync_mode = 'INCREMENTAL';
-- syncMode=FULL/CUSTOM_SQL 且 dataSaveMode=APPEND_DATA 的任务迁移为 INSERT
UPDATE etl_job SET write_mode = 'INSERT' WHERE sync_mode IN ('FULL', 'CUSTOM_SQL') AND data_save_mode = 'APPEND_DATA';

-- changeset etl:runtime-retry context:plugin-etl
-- comment ETL 任务与实例表新增运行期失败自动重跑字段（提交阶段重试由 engine.max-retry 控制，此处补齐运行期失败重跑）
ALTER TABLE etl_job ADD COLUMN IF NOT EXISTS retry_count int DEFAULT 0;
COMMENT ON COLUMN etl_job.retry_count IS '运行期失败自动重跑次数（0：不自动重跑）';
ALTER TABLE etl_job ADD COLUMN IF NOT EXISTS retry_interval_seconds int DEFAULT 60;
COMMENT ON COLUMN etl_job.retry_interval_seconds IS '运行期失败自动重跑间隔（秒）';
ALTER TABLE etl_job_instance ADD COLUMN IF NOT EXISTS runtime_retry_count int DEFAULT 0;
COMMENT ON COLUMN etl_job_instance.runtime_retry_count IS '运行期自动重跑次数（重跑链路累计）';
ALTER TABLE etl_job_instance ADD COLUMN IF NOT EXISTS next_retry_time timestamp DEFAULT NULL;
COMMENT ON COLUMN etl_job_instance.next_retry_time IS '下次自动重跑时间（为空表示无待重跑计划）';
CREATE INDEX IF NOT EXISTS idx_status_next_retry ON etl_job_instance(status, next_retry_time);

-- changeset etl:instance-cleanup-permission context:plugin-etl
-- comment 新增实例删除与历史清理按钮权限，并授予内置管理员角色
INSERT INTO sys_menu
(id, title, parent_id, type, path, name, component, redirect, icon, is_external, is_cache, is_hidden, permission, sort, status, create_user, create_time) VALUES
(13035, '删除', 13030, 3, NULL, NULL, NULL, NULL, NULL, false, false, false, 'etl:instance:delete', 5, 1, 1, NOW()),
(13036, '清理历史', 13030, 3, NULL, NULL, NULL, NULL, NULL, false, false, false, 'etl:instance:clean', 6, 1, 1, NOW());

INSERT INTO sys_role_menu (role_id, menu_id) VALUES (1, 13035), (1, 13036);


-- changeset etl:metadata-table-ops-permission context:plugin-etl
-- comment 元数据浏览新增“清空表”“删除表”按钮权限，并授予内置管理员角色
INSERT INTO sys_menu
(id, title, parent_id, type, path, name, component, redirect, icon, is_external, is_cache, is_hidden, permission, sort, status, create_user, create_time) VALUES
(13094, '清空表', 13090, 3, NULL, NULL, NULL, NULL, NULL, false, false, false, 'etl:metadata:truncate', 4, 1, 1, NOW()),
(13095, '删除表', 13090, 3, NULL, NULL, NULL, NULL, NULL, false, false, false, 'etl:metadata:drop', 5, 1, 1, NOW());

INSERT INTO sys_role_menu (role_id, menu_id) VALUES (1, 13094), (1, 13095);

-- changeset etl:merge-sql-console-into-metadata context:plugin-etl
-- comment 原「SQL 工作台」页面已合并进「元数据」页的 SQL 查询页签：移除工作台页面菜单，并把执行/查询按钮权限挂到「元数据」菜单下
-- 1. 将「执行 SQL」「查询数据」按钮权限迁移到「元数据」菜单（13090），避免角色授权丢失
UPDATE sys_menu SET parent_id = 13090, sort = 6 WHERE id = 13071;
UPDATE sys_menu SET parent_id = 13090, sort = 7 WHERE id = 13072;
-- 2. 移除 SQL 工作台页面菜单（13070）及其角色关联
DELETE FROM sys_role_menu WHERE menu_id = 13070;
DELETE FROM sys_menu WHERE id = 13070;

-- changeset etl:fix-permission-codes context:plugin-etl
-- comment 修正任务分类与数据源启停的权限标识，与控制器实际校验的权限码对齐
-- 任务分类：控制器路径为 /etl/job-category，CRUD 框架按路径生成 etl:job-category:*，原种子写作 etl:category:*
UPDATE sys_menu SET permission = 'etl:job-category:list'   WHERE id = 13041;
UPDATE sys_menu SET permission = 'etl:job-category:get'    WHERE id = 13042;
UPDATE sys_menu SET permission = 'etl:job-category:create' WHERE id = 13043;
UPDATE sys_menu SET permission = 'etl:job-category:update' WHERE id = 13044;
UPDATE sys_menu SET permission = 'etl:job-category:delete' WHERE id = 13045;
-- 数据源启停：EtlDataSourceController#updateStatus 校验 etl:datasource:update，原种子写作 etl:datasource:status
UPDATE sys_menu SET permission = 'etl:datasource:update' WHERE id = 13017;

-- changeset etl:metadata-menu context:plugin-etl
-- comment 补齐 PostgreSQL 侧缺失的元数据浏览菜单与按钮权限（MySQL 侧已有同名 changeset）
INSERT INTO sys_menu
(id, title, parent_id, type, path, name, component, icon, is_external, is_cache, is_hidden, permission, sort, status, create_user, create_time) VALUES
(13090, '元数据', 13000, 2, '/etl/metadata', 'EtlMetadata', 'etl/metadata/index', 'eye', false, false, false, NULL, 2, 1, 1, NOW()),
(13091, '查看', 13090, 3, NULL, NULL, NULL, NULL, false, false, false, 'etl:metadata:list', 1, 1, 1, NOW()),
(13092, '生成DDL', 13090, 3, NULL, NULL, NULL, NULL, false, false, false, 'etl:metadata:ddl', 2, 1, 1, NOW()),
(13093, '一键建表', 13090, 3, NULL, NULL, NULL, NULL, false, false, false, 'etl:metadata:execute', 3, 1, 1, NOW())
ON CONFLICT (id) DO NOTHING;

INSERT INTO sys_role_menu (role_id, menu_id) VALUES
(1, 13090), (1, 13091), (1, 13092), (1, 13093)
ON CONFLICT DO NOTHING;

-- changeset etl:connector-menu context:plugin-etl
-- comment 新增连接器菜单与查看按钮权限，并授予内置管理员角色
-- 连接器接口（EtlConnectorController）统一校验 etl:connector:list，种子此前缺少菜单与权限
INSERT INTO sys_menu
(id, title, parent_id, type, path, name, component, redirect, icon, is_external, is_cache, is_hidden, permission, sort, status, create_user, create_time) VALUES
(13075, '连接器', 13000, 2, '/etl/connector', 'EtlConnector', 'etl/connector/index', NULL, 'link', false, false, false, NULL, 2, 1, 1, NOW()),
(13076, '查看', 13075, 3, NULL, NULL, NULL, NULL, NULL, false, false, false, 'etl:connector:list', 1, 1, 1, NOW())
ON CONFLICT (id) DO NOTHING;

INSERT INTO sys_role_menu (role_id, menu_id) VALUES (1, 13075), (1, 13076)
ON CONFLICT DO NOTHING;

-- 连接器排在「数据源」之后，其余二级菜单顺序依次后移
UPDATE sys_menu SET sort = 3 WHERE id = 13090;
UPDATE sys_menu SET sort = 4 WHERE id = 13040;
UPDATE sys_menu SET sort = 5 WHERE id = 13020;
UPDATE sys_menu SET sort = 6 WHERE id = 13030;
UPDATE sys_menu SET sort = 7 WHERE id = 13060;
UPDATE sys_menu SET sort = 8 WHERE id = 13050;

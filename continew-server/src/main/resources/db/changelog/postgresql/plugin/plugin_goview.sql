-- liquibase formatted sql

-- changeset wyf:1
-- validCheckSum: 9:0ab51a8d7885a78cc26e6fb7dd0f3dc5
-- comment 初始化 GoView 大屏适配插件数据表及菜单
CREATE TABLE IF NOT EXISTS "goview_project" (
    "id"                int8          NOT NULL,
    "tenant_id"         int8          NOT NULL,
    "project_name"      varchar(100)  NOT NULL,
    "state"             int2          NOT NULL DEFAULT -1,
    "index_image"       varchar(500)  DEFAULT NULL,
    "remarks"           varchar(500)  DEFAULT NULL,
    "draft_content"     text,
    "published_content" text,
    "published_version" int4          NOT NULL DEFAULT 0,
    "version"           int4          NOT NULL DEFAULT 0,
    "create_user"       int8          NOT NULL,
    "create_time"       timestamp     NOT NULL,
    "update_user"       int8          DEFAULT NULL,
    "update_time"       timestamp     DEFAULT NULL,
    "deleted"           int8          NOT NULL DEFAULT 0,
    PRIMARY KEY ("id")
);
CREATE INDEX "idx_goview_project_tenant" ON "goview_project" ("tenant_id", "deleted");
CREATE INDEX "idx_goview_project_state"  ON "goview_project" ("tenant_id", "state", "deleted");
COMMENT ON COLUMN "goview_project"."id"                IS 'ID';
COMMENT ON COLUMN "goview_project"."tenant_id"         IS '租户ID';
COMMENT ON COLUMN "goview_project"."project_name"      IS '项目名称';
COMMENT ON COLUMN "goview_project"."state"             IS '发布状态（-1：未发布；1：已发布）';
COMMENT ON COLUMN "goview_project"."index_image"       IS '缩略图地址';
COMMENT ON COLUMN "goview_project"."remarks"           IS '备注';
COMMENT ON COLUMN "goview_project"."draft_content"     IS '草稿内容';
COMMENT ON COLUMN "goview_project"."published_content" IS '已发布快照';
COMMENT ON COLUMN "goview_project"."published_version" IS '发布版本号';
COMMENT ON COLUMN "goview_project"."version"           IS '乐观锁版本';
COMMENT ON COLUMN "goview_project"."create_user"       IS '创建人';
COMMENT ON COLUMN "goview_project"."create_time"       IS '创建时间';
COMMENT ON COLUMN "goview_project"."update_user"       IS '修改人';
COMMENT ON COLUMN "goview_project"."update_time"       IS '修改时间';
COMMENT ON COLUMN "goview_project"."deleted"           IS '是否已删除（0：否；id：是）';
COMMENT ON TABLE  "goview_project"                     IS 'GoView 大屏项目';

-- 初始化默认菜单（9000 段：原代码生成器菜单已由 plugin_generator_removal.sql 清理）
INSERT INTO "sys_menu"
("id", "title", "parent_id", "type", "path", "name", "component", "redirect", "icon", "is_external", "is_cache", "is_hidden", "permission", "sort", "status", "create_user", "create_time")
VALUES
(9000, '报表中心', 0, 1, '/reports', 'Reports', 'Layout', '/reports/list', 'chart', false, false, false, NULL, 9, 1, 1, NOW()),
(9010, '报表列表', 9000, 2, '/reports/list', 'ReportList', 'reports/list/index', NULL, 'list', false, false, false, 'report:goview:list', 1, 1, 1, NOW()),
(9011, '新建', 9010, 3, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 'report:goview:create', 1, 1, 1, NOW()),
(9012, '发布', 9010, 3, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 'report:goview:publish', 2, 1, 1, NOW()),
(9013, '删除', 9010, 3, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 'report:goview:delete', 3, 1, 1, NOW()),
(9020, '报表设计', 9000, 2, '/reports/design', 'ReportDesign', 'reports/design/index', NULL, 'palette', false, false, true, 'report:goview:design', 2, 1, 1, NOW()),
(9030, '报表查看', 9000, 2, '/reports/view', 'ReportView', 'reports/view/index', NULL, 'eye', false, false, true, 'report:goview:view', 3, 1, 1, NOW());

-- changeset wyf:2
-- comment 为存量租户套餐授权报表中心菜单
-- 新菜单对存量套餐不可见，补齐授权；已含该菜单的套餐不重复插入
INSERT INTO "tenant_package_menu" ("package_id", "menu_id")
SELECT p."id", m."menu_id"
FROM "tenant_package" p
CROSS JOIN (
    SELECT 9000 AS "menu_id" UNION ALL SELECT 9010 UNION ALL SELECT 9011
    UNION ALL SELECT 9012 UNION ALL SELECT 9013 UNION ALL SELECT 9020 UNION ALL SELECT 9030
) m
WHERE p."deleted" = 0
  AND NOT EXISTS (
      SELECT 1 FROM "tenant_package_menu" pm
      WHERE pm."package_id" = p."id" AND pm."menu_id" = m."menu_id"
  );

-- changeset wyf:3
-- comment GoView 外部数据源与数据集：建表、菜单及存量套餐授权
CREATE TABLE IF NOT EXISTS "goview_datasource" (
    "id"            int8          NOT NULL,
    "tenant_id"     int8          NOT NULL,
    "name"          varchar(100)  NOT NULL,
    "code"          varchar(64)   NOT NULL,
    "db_type"       varchar(32)   NOT NULL,
    "jdbc_url"      varchar(500)  NOT NULL,
    "username"      varchar(100)  NOT NULL,
    "password"      varchar(500)  NOT NULL,
    "pool_size"     int4          NOT NULL DEFAULT 5,
    "query_timeout" int4          NOT NULL DEFAULT 30,
    "status"        int2          NOT NULL DEFAULT 1,
    "remarks"       varchar(500)  DEFAULT NULL,
    "create_user"   int8          NOT NULL,
    "create_time"   timestamp     NOT NULL,
    "update_user"   int8          DEFAULT NULL,
    "update_time"   timestamp     DEFAULT NULL,
    "deleted"       int8          NOT NULL DEFAULT 0,
    PRIMARY KEY ("id"),
    CONSTRAINT "uk_goview_ds_code" UNIQUE ("tenant_id", "code", "deleted")
);
CREATE INDEX "idx_goview_ds_tenant" ON "goview_datasource" ("tenant_id", "deleted");
COMMENT ON COLUMN "goview_datasource"."id"            IS 'ID';
COMMENT ON COLUMN "goview_datasource"."tenant_id"     IS '租户ID';
COMMENT ON COLUMN "goview_datasource"."name"          IS '数据源名称';
COMMENT ON COLUMN "goview_datasource"."code"          IS '唯一编码';
COMMENT ON COLUMN "goview_datasource"."db_type"       IS '库型：MYSQL/POSTGRESQL/ORACLE/DM';
COMMENT ON COLUMN "goview_datasource"."jdbc_url"      IS 'JDBC 地址';
COMMENT ON COLUMN "goview_datasource"."username"      IS '账号';
COMMENT ON COLUMN "goview_datasource"."password"      IS '密码（字段加密密文）';
COMMENT ON COLUMN "goview_datasource"."pool_size"     IS '最大连接数';
COMMENT ON COLUMN "goview_datasource"."query_timeout" IS '单次查询超时（秒）';
COMMENT ON COLUMN "goview_datasource"."status"        IS '状态（1：启用；2：停用）';
COMMENT ON COLUMN "goview_datasource"."remarks"       IS '备注';
COMMENT ON COLUMN "goview_datasource"."create_user"   IS '创建人';
COMMENT ON COLUMN "goview_datasource"."create_time"   IS '创建时间';
COMMENT ON COLUMN "goview_datasource"."update_user"   IS '修改人';
COMMENT ON COLUMN "goview_datasource"."update_time"   IS '修改时间';
COMMENT ON COLUMN "goview_datasource"."deleted"       IS '是否已删除（0：否；id：是）';
COMMENT ON TABLE  "goview_datasource"                 IS 'GoView 数据源';

CREATE TABLE IF NOT EXISTS "goview_dataset" (
    "id"            int8          NOT NULL,
    "tenant_id"     int8          NOT NULL,
    "datasource_id" int8          NOT NULL,
    "code"          varchar(64)   NOT NULL,
    "name"          varchar(100)  NOT NULL,
    "sql_text"      text          NOT NULL,
    "params_json"   varchar(2000) DEFAULT NULL,
    "max_rows"      int4          NOT NULL DEFAULT 2000,
    "cache_seconds" int4          NOT NULL DEFAULT 0,
    "status"        int2          NOT NULL DEFAULT 1,
    "remarks"       varchar(500)  DEFAULT NULL,
    "create_user"   int8          NOT NULL,
    "create_time"   timestamp     NOT NULL,
    "update_user"   int8          DEFAULT NULL,
    "update_time"   timestamp     DEFAULT NULL,
    "deleted"       int8          NOT NULL DEFAULT 0,
    PRIMARY KEY ("id"),
    CONSTRAINT "uk_goview_dataset_code" UNIQUE ("tenant_id", "code", "deleted")
);
CREATE INDEX "idx_goview_dataset_ds" ON "goview_dataset" ("datasource_id");
COMMENT ON COLUMN "goview_dataset"."id"            IS 'ID';
COMMENT ON COLUMN "goview_dataset"."tenant_id"     IS '租户ID';
COMMENT ON COLUMN "goview_dataset"."datasource_id" IS '数据源ID';
COMMENT ON COLUMN "goview_dataset"."code"          IS '唯一编码';
COMMENT ON COLUMN "goview_dataset"."name"          IS '数据集名称';
COMMENT ON COLUMN "goview_dataset"."sql_text"      IS '只读 SELECT';
COMMENT ON COLUMN "goview_dataset"."params_json"   IS '参数定义 [{name,type,required,default}]';
COMMENT ON COLUMN "goview_dataset"."max_rows"      IS '返回行数上限';
COMMENT ON COLUMN "goview_dataset"."cache_seconds" IS '结果缓存秒数（0 不缓存）';
COMMENT ON COLUMN "goview_dataset"."status"        IS '状态（1：启用；2：停用）';
COMMENT ON COLUMN "goview_dataset"."remarks"       IS '备注';
COMMENT ON COLUMN "goview_dataset"."create_user"   IS '创建人';
COMMENT ON COLUMN "goview_dataset"."create_time"   IS '创建时间';
COMMENT ON COLUMN "goview_dataset"."update_user"   IS '修改人';
COMMENT ON COLUMN "goview_dataset"."update_time"   IS '修改时间';
COMMENT ON COLUMN "goview_dataset"."deleted"       IS '是否已删除（0：否；id：是）';
COMMENT ON TABLE  "goview_dataset"                  IS 'GoView 数据集';

-- 数据源与数据集管理页及其按钮挂在报表中心下；权限码只由管理员角色持有
INSERT INTO "sys_menu"
("id", "title", "parent_id", "type", "path", "name", "component", "redirect", "icon", "is_external", "is_cache", "is_hidden", "permission", "sort", "status", "create_user", "create_time")
VALUES
(9040, '数据源管理', 9000, 2, '/reports/datasources', 'ReportDatasource', 'reports/datasources/index', NULL, 'database', false, false, false, 'report:goview:datasource:list', 4, 1, 1, NOW()),
(9041, '新增', 9040, 3, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 'report:goview:datasource:create', 1, 1, 1, NOW()),
(9042, '修改', 9040, 3, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 'report:goview:datasource:edit', 2, 1, 1, NOW()),
(9043, '删除', 9040, 3, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 'report:goview:datasource:delete', 3, 1, 1, NOW()),
(9044, '测试连接', 9040, 3, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 'report:goview:datasource:test', 4, 1, 1, NOW()),
(9050, '数据集管理', 9000, 2, '/reports/datasets', 'ReportDataset', 'reports/datasets/index', NULL, 'table-2', false, false, false, 'report:goview:dataset:list', 5, 1, 1, NOW()),
(9051, '新增', 9050, 3, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 'report:goview:dataset:create', 1, 1, 1, NOW()),
(9052, '修改', 9050, 3, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 'report:goview:dataset:edit', 2, 1, 1, NOW()),
(9053, '删除', 9050, 3, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 'report:goview:dataset:delete', 3, 1, 1, NOW());

INSERT INTO "tenant_package_menu" ("package_id", "menu_id")
SELECT p."id", m."menu_id"
FROM "tenant_package" p
CROSS JOIN (
    SELECT 9040 AS "menu_id" UNION ALL SELECT 9041 UNION ALL SELECT 9042
    UNION ALL SELECT 9043 UNION ALL SELECT 9044 UNION ALL SELECT 9050
    UNION ALL SELECT 9051 UNION ALL SELECT 9052 UNION ALL SELECT 9053
) m
WHERE p."deleted" = 0
  AND NOT EXISTS (
      SELECT 1 FROM "tenant_package_menu" pm
      WHERE pm."package_id" = p."id" AND pm."menu_id" = m."menu_id"
  );

-- changeset wyf:4
-- comment 隐藏报表设计与报表查看菜单，仅保留列表页行内入口
UPDATE "sys_menu" SET "is_hidden" = TRUE WHERE "id" IN (9020, 9030);

-- changeset wyf:5
-- comment GoView 报表与数据集分类：分类表、对象归属列及分类维护权限
CREATE TABLE IF NOT EXISTS "goview_category" (
    "id"          int8         NOT NULL,
    "tenant_id"   int8         NOT NULL,
    "biz_type"    varchar(16)  NOT NULL,
    "parent_id"   int8         NOT NULL DEFAULT 0,
    "name"        varchar(100) NOT NULL,
    "sort"        int4         NOT NULL DEFAULT 0,
    "create_user" int8         NOT NULL,
    "create_time" timestamp    NOT NULL,
    "update_user" int8         DEFAULT NULL,
    "update_time" timestamp    DEFAULT NULL,
    "deleted"     int8         NOT NULL DEFAULT 0,
    PRIMARY KEY ("id"),
    CONSTRAINT "uk_goview_category_name" UNIQUE ("tenant_id", "biz_type", "parent_id", "name", "deleted")
);
COMMENT ON COLUMN "goview_category"."id"          IS 'ID';
COMMENT ON COLUMN "goview_category"."tenant_id"   IS '租户ID';
COMMENT ON COLUMN "goview_category"."biz_type"    IS '业务类型（report：报表；dataset：数据集）';
COMMENT ON COLUMN "goview_category"."parent_id"   IS '父分类ID（0：根分类）';
COMMENT ON COLUMN "goview_category"."name"        IS '分类名称';
COMMENT ON COLUMN "goview_category"."sort"        IS '排序';
COMMENT ON COLUMN "goview_category"."create_user" IS '创建人';
COMMENT ON COLUMN "goview_category"."create_time" IS '创建时间';
COMMENT ON COLUMN "goview_category"."update_user" IS '修改人';
COMMENT ON COLUMN "goview_category"."update_time" IS '修改时间';
COMMENT ON COLUMN "goview_category"."deleted"     IS '是否已删除（0：否；id：是）';
COMMENT ON TABLE  "goview_category"               IS 'GoView 报表与数据集分类';

ALTER TABLE "goview_project" ADD COLUMN "category_id" int8 DEFAULT NULL;
CREATE INDEX "idx_goview_project_category" ON "goview_project" ("tenant_id", "category_id", "deleted");
COMMENT ON COLUMN "goview_project"."category_id" IS '分类ID（NULL：未分类）';

ALTER TABLE "goview_dataset" ADD COLUMN "category_id" int8 DEFAULT NULL;
CREATE INDEX "idx_goview_dataset_category" ON "goview_dataset" ("tenant_id", "category_id", "deleted");
COMMENT ON COLUMN "goview_dataset"."category_id" IS '分类ID（NULL：未分类）';

-- 分类维护按钮挂在报表列表下，权限码与 GOVIEW_PERMISSIONS 保持同名
INSERT INTO "sys_menu"
("id", "title", "parent_id", "type", "path", "name", "component", "redirect", "icon", "is_external", "is_cache", "is_hidden", "permission", "sort", "status", "create_user", "create_time")
VALUES
(9014, '新建分类', 9010, 3, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 'report:goview:category:create', 4, 1, 1, NOW()),
(9015, '修改分类', 9010, 3, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 'report:goview:category:update', 5, 1, 1, NOW()),
(9016, '删除分类', 9010, 3, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 'report:goview:category:delete', 6, 1, 1, NOW());

INSERT INTO "tenant_package_menu" ("package_id", "menu_id")
SELECT p."id", m."menu_id"
FROM "tenant_package" p
CROSS JOIN (
    SELECT 9014 AS "menu_id" UNION ALL SELECT 9015 UNION ALL SELECT 9016
) m
WHERE p."deleted" = 0
  AND NOT EXISTS (
      SELECT 1 FROM "tenant_package_menu" pm
      WHERE pm."package_id" = p."id" AND pm."menu_id" = m."menu_id"
  );

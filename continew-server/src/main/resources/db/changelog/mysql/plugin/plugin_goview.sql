-- liquibase formatted sql

-- changeset wyf:1
-- validCheckSum: 9:516f1f707920612cd21b1798c94787de
-- comment 初始化 GoView 大屏适配插件数据表及菜单
CREATE TABLE IF NOT EXISTS `goview_project` (
    `id`                bigint       NOT NULL                     COMMENT 'ID',
    `tenant_id`         bigint       NOT NULL                     COMMENT '租户ID',
    `project_name`      varchar(100) NOT NULL                     COMMENT '项目名称',
    `state`             tinyint      NOT NULL DEFAULT -1          COMMENT '发布状态（-1：未发布；1：已发布）',
    `index_image`       varchar(500) DEFAULT NULL                 COMMENT '缩略图地址',
    `remarks`           varchar(500) DEFAULT NULL                 COMMENT '备注',
    `draft_content`     longtext                                  COMMENT '草稿内容',
    `published_content` longtext                                  COMMENT '已发布快照',
    `published_version` int          NOT NULL DEFAULT 0           COMMENT '发布版本号',
    `version`           int          NOT NULL DEFAULT 0           COMMENT '乐观锁版本',
    `create_user`       bigint       NOT NULL                     COMMENT '创建人',
    `create_time`       datetime     NOT NULL                     COMMENT '创建时间',
    `update_user`       bigint       DEFAULT NULL                 COMMENT '修改人',
    `update_time`       datetime     DEFAULT NULL                 COMMENT '修改时间',
    `deleted`           bigint       NOT NULL DEFAULT 0           COMMENT '是否已删除（0：否；id：是）',
    PRIMARY KEY (`id`),
    INDEX `idx_goview_project_tenant` (`tenant_id`, `deleted`),
    INDEX `idx_goview_project_state` (`tenant_id`, `state`, `deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='GoView 大屏项目';

-- 初始化默认菜单（9000 段：原代码生成器菜单已由 plugin_generator_removal.sql 清理）
INSERT INTO `sys_menu`
(`id`, `title`, `parent_id`, `type`, `path`, `name`, `component`, `redirect`, `icon`, `is_external`, `is_cache`, `is_hidden`, `permission`, `sort`, `status`, `create_user`, `create_time`)
VALUES
(9000, '报表中心', 0, 1, '/reports', 'Reports', 'Layout', '/reports/list', 'chart', b'0', b'0', b'0', NULL, 9, 1, 1, NOW()),
(9010, '报表列表', 9000, 2, '/reports/list', 'ReportList', 'reports/list/index', NULL, 'list', b'0', b'0', b'0', 'report:goview:list', 1, 1, 1, NOW()),
(9011, '新建', 9010, 3, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 'report:goview:create', 1, 1, 1, NOW()),
(9012, '发布', 9010, 3, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 'report:goview:publish', 2, 1, 1, NOW()),
(9013, '删除', 9010, 3, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 'report:goview:delete', 3, 1, 1, NOW()),
(9020, '报表设计', 9000, 2, '/reports/design', 'ReportDesign', 'reports/design/index', NULL, 'palette', b'0', b'0', b'1', 'report:goview:design', 2, 1, 1, NOW()),
(9030, '报表查看', 9000, 2, '/reports/view', 'ReportView', 'reports/view/index', NULL, 'eye', b'0', b'0', b'1', 'report:goview:view', 3, 1, 1, NOW());

-- changeset wyf:2
-- comment 为存量租户套餐授权报表中心菜单
-- 新菜单对存量套餐不可见，补齐授权；已含该菜单的套餐不重复插入
INSERT INTO `tenant_package_menu` (`package_id`, `menu_id`)
SELECT p.`id`, m.`menu_id`
FROM `tenant_package` p
CROSS JOIN (
    SELECT 9000 AS `menu_id` UNION ALL SELECT 9010 UNION ALL SELECT 9011
    UNION ALL SELECT 9012 UNION ALL SELECT 9013 UNION ALL SELECT 9020 UNION ALL SELECT 9030
) m
WHERE p.`deleted` = 0
  AND NOT EXISTS (
      SELECT 1 FROM `tenant_package_menu` pm
      WHERE pm.`package_id` = p.`id` AND pm.`menu_id` = m.`menu_id`
  );

-- changeset wyf:3
-- comment GoView 外部数据源与数据集：建表、菜单及存量套餐授权
CREATE TABLE IF NOT EXISTS `goview_datasource` (
    `id`            bigint       NOT NULL                     COMMENT 'ID',
    `tenant_id`     bigint       NOT NULL                     COMMENT '租户ID',
    `name`          varchar(100) NOT NULL                     COMMENT '数据源名称',
    `code`          varchar(64)  NOT NULL                     COMMENT '唯一编码',
    `db_type`       varchar(32)  NOT NULL                     COMMENT '库型：MYSQL/POSTGRESQL/ORACLE/DM',
    `jdbc_url`      varchar(500) NOT NULL                     COMMENT 'JDBC 地址',
    `username`      varchar(100) NOT NULL                     COMMENT '账号',
    `password`      varchar(500) NOT NULL                     COMMENT '密码（字段加密密文）',
    `pool_size`     int          NOT NULL DEFAULT 5          COMMENT '最大连接数',
    `query_timeout` int          NOT NULL DEFAULT 30         COMMENT '单次查询超时（秒）',
    `status`        tinyint      NOT NULL DEFAULT 1          COMMENT '状态（1：启用；2：停用）',
    `remarks`       varchar(500) DEFAULT NULL                 COMMENT '备注',
    `create_user`   bigint       NOT NULL                    COMMENT '创建人',
    `create_time`   datetime     NOT NULL                    COMMENT '创建时间',
    `update_user`   bigint       DEFAULT NULL                COMMENT '修改人',
    `update_time`   datetime     DEFAULT NULL                COMMENT '修改时间',
    `deleted`       bigint       NOT NULL DEFAULT 0          COMMENT '是否已删除（0：否；id：是）',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_goview_ds_code` (`tenant_id`, `code`, `deleted`),
    KEY `idx_goview_ds_tenant` (`tenant_id`, `deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='GoView 数据源';

CREATE TABLE IF NOT EXISTS `goview_dataset` (
    `id`            bigint       NOT NULL                     COMMENT 'ID',
    `tenant_id`     bigint       NOT NULL                     COMMENT '租户ID',
    `datasource_id` bigint       NOT NULL                     COMMENT '数据源ID',
    `code`          varchar(64)  NOT NULL                     COMMENT '唯一编码',
    `name`          varchar(100) NOT NULL                     COMMENT '数据集名称',
    `sql_text`      text         NOT NULL                     COMMENT '只读 SELECT',
    `params_json`   varchar(2000) DEFAULT NULL                COMMENT '参数定义 [{name,type,required,default}]',
    `max_rows`      int          NOT NULL DEFAULT 2000        COMMENT '返回行数上限',
    `cache_seconds` int          NOT NULL DEFAULT 0           COMMENT '结果缓存秒数（0 不缓存）',
    `status`        tinyint      NOT NULL DEFAULT 1          COMMENT '状态（1：启用；2：停用）',
    `remarks`       varchar(500) DEFAULT NULL                 COMMENT '备注',
    `create_user`   bigint       NOT NULL                    COMMENT '创建人',
    `create_time`   datetime     NOT NULL                    COMMENT '创建时间',
    `update_user`   bigint       DEFAULT NULL                COMMENT '修改人',
    `update_time`   datetime     DEFAULT NULL                COMMENT '修改时间',
    `deleted`       bigint       NOT NULL DEFAULT 0          COMMENT '是否已删除（0：否；id：是）',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_goview_dataset_code` (`tenant_id`, `code`, `deleted`),
    KEY `idx_goview_dataset_ds` (`datasource_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='GoView 数据集';

-- 数据源与数据集管理页及其按钮挂在报表中心下；权限码只由管理员角色持有
INSERT INTO `sys_menu`
(`id`, `title`, `parent_id`, `type`, `path`, `name`, `component`, `redirect`, `icon`, `is_external`, `is_cache`, `is_hidden`, `permission`, `sort`, `status`, `create_user`, `create_time`)
VALUES
(9040, '数据源管理', 9000, 2, '/reports/datasources', 'ReportDatasource', 'reports/datasources/index', NULL, 'database', b'0', b'0', b'0', 'report:goview:datasource:list', 4, 1, 1, NOW()),
(9041, '新增', 9040, 3, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 'report:goview:datasource:create', 1, 1, 1, NOW()),
(9042, '修改', 9040, 3, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 'report:goview:datasource:edit', 2, 1, 1, NOW()),
(9043, '删除', 9040, 3, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 'report:goview:datasource:delete', 3, 1, 1, NOW()),
(9044, '测试连接', 9040, 3, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 'report:goview:datasource:test', 4, 1, 1, NOW()),
(9050, '数据集管理', 9000, 2, '/reports/datasets', 'ReportDataset', 'reports/datasets/index', NULL, 'table-2', b'0', b'0', b'0', 'report:goview:dataset:list', 5, 1, 1, NOW()),
(9051, '新增', 9050, 3, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 'report:goview:dataset:create', 1, 1, 1, NOW()),
(9052, '修改', 9050, 3, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 'report:goview:dataset:edit', 2, 1, 1, NOW()),
(9053, '删除', 9050, 3, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 'report:goview:dataset:delete', 3, 1, 1, NOW());

INSERT INTO `tenant_package_menu` (`package_id`, `menu_id`)
SELECT p.`id`, m.`menu_id`
FROM `tenant_package` p
CROSS JOIN (
    SELECT 9040 AS `menu_id` UNION ALL SELECT 9041 UNION ALL SELECT 9042
    UNION ALL SELECT 9043 UNION ALL SELECT 9044 UNION ALL SELECT 9050
    UNION ALL SELECT 9051 UNION ALL SELECT 9052 UNION ALL SELECT 9053
) m
WHERE p.`deleted` = 0
  AND NOT EXISTS (
      SELECT 1 FROM `tenant_package_menu` pm
      WHERE pm.`package_id` = p.`id` AND pm.`menu_id` = m.`menu_id`
  );

-- changeset wyf:4
-- comment 隐藏报表设计与报表查看菜单，仅保留列表页行内入口
UPDATE `sys_menu` SET `is_hidden` = b'1' WHERE `id` IN (9020, 9030);

-- changeset wyf:5
-- comment GoView 报表与数据集分类：分类表、对象归属列及分类维护权限
CREATE TABLE IF NOT EXISTS `goview_category` (
    `id`          bigint       NOT NULL                     COMMENT 'ID',
    `tenant_id`   bigint       NOT NULL                     COMMENT '租户ID',
    `biz_type`    varchar(16)  NOT NULL                     COMMENT '业务类型（report：报表；dataset：数据集）',
    `parent_id`   bigint       NOT NULL DEFAULT 0           COMMENT '父分类ID（0：根分类）',
    `name`        varchar(100) NOT NULL                     COMMENT '分类名称',
    `sort`        int          NOT NULL DEFAULT 0           COMMENT '排序',
    `create_user` bigint       NOT NULL                     COMMENT '创建人',
    `create_time` datetime     NOT NULL                     COMMENT '创建时间',
    `update_user` bigint       DEFAULT NULL                 COMMENT '修改人',
    `update_time` datetime     DEFAULT NULL                 COMMENT '修改时间',
    `deleted`     bigint       NOT NULL DEFAULT 0           COMMENT '是否已删除（0：否；id：是）',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_goview_category_name` (`tenant_id`, `biz_type`, `parent_id`, `name`, `deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='GoView 报表与数据集分类';

ALTER TABLE `goview_project`
    ADD COLUMN `category_id` bigint DEFAULT NULL COMMENT '分类ID（NULL：未分类）' AFTER `tenant_id`,
    ADD KEY `idx_goview_project_category` (`tenant_id`, `category_id`, `deleted`);

ALTER TABLE `goview_dataset`
    ADD COLUMN `category_id` bigint DEFAULT NULL COMMENT '分类ID（NULL：未分类）' AFTER `datasource_id`,
    ADD KEY `idx_goview_dataset_category` (`tenant_id`, `category_id`, `deleted`);

-- 分类维护按钮挂在报表列表下，权限码与 GOVIEW_PERMISSIONS 保持同名
INSERT INTO `sys_menu`
(`id`, `title`, `parent_id`, `type`, `path`, `name`, `component`, `redirect`, `icon`, `is_external`, `is_cache`, `is_hidden`, `permission`, `sort`, `status`, `create_user`, `create_time`)
VALUES
(9014, '新建分类', 9010, 3, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 'report:goview:category:create', 4, 1, 1, NOW()),
(9015, '修改分类', 9010, 3, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 'report:goview:category:update', 5, 1, 1, NOW()),
(9016, '删除分类', 9010, 3, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 'report:goview:category:delete', 6, 1, 1, NOW());

INSERT INTO `tenant_package_menu` (`package_id`, `menu_id`)
SELECT p.`id`, m.`menu_id`
FROM `tenant_package` p
CROSS JOIN (
    SELECT 9014 AS `menu_id` UNION ALL SELECT 9015 UNION ALL SELECT 9016
) m
WHERE p.`deleted` = 0
  AND NOT EXISTS (
      SELECT 1 FROM `tenant_package_menu` pm
      WHERE pm.`package_id` = p.`id` AND pm.`menu_id` = m.`menu_id`
  );

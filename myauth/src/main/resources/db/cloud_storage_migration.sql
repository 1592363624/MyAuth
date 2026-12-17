-- ============================================================================
-- 配置云（轻量对象存储）迁移脚本
--
-- 服务启动时会自动完成以下 DDL（幂等，失败仅告警不阻塞启动）；
-- 数据库账号无 DDL 权限时，请手动在 MyAuth 连接的 MySQL 库执行本文件。
--
-- 包含：
--   1. ma_cloud_file             配置文件元数据
--   2. ma_cloud_space            共享空间（资料入口）
--   3. ma_cloud_grant            空间授权（按位：1=下载，2=上传）
--   4. ma_cloud_share            下载分享链接
--   5. ma_cloud_download_request 下载审核申请
--   6. ma_cloud_access_log       访问与流量日志
--   7. ma_config 配置云开关/审核/限额字段
--   8. ma_menu 管理端审核菜单（并追加到超级管理员角色）
-- ============================================================================

CREATE TABLE IF NOT EXISTS ma_cloud_file (
  id              INT          NOT NULL AUTO_INCREMENT,
  from_soft_id    INT          NOT NULL COMMENT '对应 ma_soft.id',
  space_id        INT          NOT NULL DEFAULT 0 COMMENT '0=个人空间，>0=共享空间ID',
  owner_user      VARCHAR(255) NOT NULL COMMENT '上传者账号（软件用户）',
  orig_name       VARCHAR(255) NOT NULL COMMENT '原始文件名',
  stored_name     VARCHAR(160) NOT NULL COMMENT '磁盘文件名',
  file_size       BIGINT       NOT NULL DEFAULT 0 COMMENT '文件大小(字节)',
  sha256          VARCHAR(64)  NULL COMMENT 'SHA-256',
  content_type    VARCHAR(128) NULL COMMENT 'Content-Type',
  description     VARCHAR(512) NULL COMMENT '资料说明',
  category        VARCHAR(32)  NOT NULL DEFAULT '' COMMENT '文件分类（如 boss_template）',
  is_public       TINYINT      NOT NULL DEFAULT 0 COMMENT '是否公开给同软件用户：0=否 1=是',
  title           VARCHAR(255) NOT NULL DEFAULT '' COMMENT '展示标题',
  meta_json       MEDIUMTEXT   NULL COMMENT '扩展元数据 JSON',
  audit_status    TINYINT      NOT NULL DEFAULT 0 COMMENT '0=免审 1=待审核 2=通过 3=拒绝',
  audit_remark    VARCHAR(255) NULL COMMENT '审核备注',
  status          TINYINT      NOT NULL DEFAULT 1 COMMENT '0=已删除 1=正常',
  uploader_ip     VARCHAR(64)  NULL,
  add_time        INT          NOT NULL COMMENT '上传时间(秒)',
  PRIMARY KEY (id),
  UNIQUE KEY uk_cloud_stored_name (stored_name),
  KEY idx_cloud_file_owner (from_soft_id, owner_user, status),
  KEY idx_cloud_file_space (space_id, status),
  KEY idx_cloud_file_audit (audit_status),
  KEY idx_cloud_file_public (from_soft_id, is_public, category, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户配置文件元数据';

-- 老库补充：公开共享 / 分类 / 标题 / 扩展元数据（MySQL 不支持 ADD COLUMN IF NOT EXISTS，请确认列不存在后执行）
-- ALTER TABLE ma_cloud_file ADD COLUMN category VARCHAR(32) NOT NULL DEFAULT '' COMMENT '文件分类（如 boss_template）';
-- ALTER TABLE ma_cloud_file ADD COLUMN is_public TINYINT NOT NULL DEFAULT 0 COMMENT '是否公开给同软件用户：0=否 1=是';
-- ALTER TABLE ma_cloud_file ADD COLUMN title VARCHAR(255) NOT NULL DEFAULT '' COMMENT '展示标题';
-- ALTER TABLE ma_cloud_file ADD COLUMN meta_json MEDIUMTEXT NULL COMMENT '扩展元数据 JSON';
-- ALTER TABLE ma_cloud_file ADD INDEX idx_cloud_file_public (from_soft_id, is_public, category, status);

CREATE TABLE IF NOT EXISTS ma_cloud_space (
  id           INT          NOT NULL AUTO_INCREMENT,
  from_soft_id INT          NOT NULL,
  owner_user   VARCHAR(255) NOT NULL COMMENT '创建者账号',
  name         VARCHAR(128) NOT NULL COMMENT '共享空间名称',
  description  VARCHAR(512) NULL,
  status       TINYINT      NOT NULL DEFAULT 1 COMMENT '0=停用 1=正常',
  add_time     INT          NOT NULL,
  PRIMARY KEY (id),
  KEY idx_cloud_space_owner (from_soft_id, owner_user, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='配置云共享空间';

CREATE TABLE IF NOT EXISTS ma_cloud_grant (
  id            INT          NOT NULL AUTO_INCREMENT,
  from_soft_id  INT          NOT NULL,
  space_id      INT          NOT NULL COMMENT '对应 ma_cloud_space.id',
  grantee_user  VARCHAR(255) NOT NULL COMMENT '被授权账号',
  permission    TINYINT      NOT NULL DEFAULT 1 COMMENT '按位：1=下载 2=上传 3=两者',
  expire_time   INT          NOT NULL DEFAULT -1 COMMENT '-1=永久，其他为Unix秒',
  status        TINYINT      NOT NULL DEFAULT 1 COMMENT '0=撤销 1=有效',
  add_time      INT          NOT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_cloud_grant (space_id, grantee_user),
  KEY idx_cloud_grant_user (from_soft_id, grantee_user, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='配置云共享空间授权';

CREATE TABLE IF NOT EXISTS ma_cloud_share (
  id             INT          NOT NULL AUTO_INCREMENT,
  from_soft_id   INT          NOT NULL,
  file_id        INT          NOT NULL COMMENT '对应 ma_cloud_file.id',
  owner_user     VARCHAR(255) NOT NULL,
  share_token    VARCHAR(64)  NOT NULL COMMENT '分享链接令牌',
  expire_time    INT          NOT NULL DEFAULT -1 COMMENT '-1=永不过期',
  max_downloads  INT          NOT NULL DEFAULT -1 COMMENT '-1=不限次数',
  download_count INT          NOT NULL DEFAULT 0,
  status         TINYINT      NOT NULL DEFAULT 1 COMMENT '1=启用 0=停用 2=待审核 3=拒绝',
  add_time       INT          NOT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_cloud_share_token (share_token),
  KEY idx_cloud_share_file (file_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='配置云下载分享链接';

CREATE TABLE IF NOT EXISTS ma_cloud_download_request (
  id             INT          NOT NULL AUTO_INCREMENT,
  from_soft_id   INT          NOT NULL,
  file_id        INT          NOT NULL,
  user_account   VARCHAR(255) NOT NULL,
  status         TINYINT      NOT NULL DEFAULT 1 COMMENT '1=待审核 2=通过 3=拒绝',
  ticket         VARCHAR(128) NULL COMMENT '审核通过后签发的短期下载票据',
  expire_time    INT          NOT NULL DEFAULT 0,
  audit_remark   VARCHAR(255) NULL,
  add_time       INT          NOT NULL,
  PRIMARY KEY (id),
  KEY idx_cloud_req_user (from_soft_id, user_account, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='配置云下载审核申请';

CREATE TABLE IF NOT EXISTS ma_cloud_access_log (
  id           BIGINT       NOT NULL AUTO_INCREMENT,
  from_soft_id INT          NOT NULL,
  user_account VARCHAR(255) NULL,
  action       VARCHAR(32)  NOT NULL COMMENT 'upload/download/share/grant/audit/deny',
  file_id      INT          NULL,
  bytes        BIGINT       NOT NULL DEFAULT 0,
  ip           VARCHAR(64)  NULL,
  detail       VARCHAR(512) NULL,
  add_time     INT          NOT NULL,
  PRIMARY KEY (id),
  KEY idx_cloud_log_time (add_time),
  KEY idx_cloud_log_user (from_soft_id, user_account, add_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='配置云访问与审计日志';

-- ---------------------------------------------------------------------------
-- ma_config 补充列（MySQL 不支持 ADD COLUMN IF NOT EXISTS，重复执行前请确认列是否存在）
-- ---------------------------------------------------------------------------
ALTER TABLE ma_config ADD COLUMN cloud_enabled TINYINT NOT NULL DEFAULT 1 COMMENT '配置云总开关：0=关闭 1=开启';
ALTER TABLE ma_config ADD COLUMN cloud_upload_audit TINYINT NOT NULL DEFAULT 0 COMMENT '上传是否需管理员审核';
ALTER TABLE ma_config ADD COLUMN cloud_download_audit TINYINT NOT NULL DEFAULT 0 COMMENT '下载是否需管理员审核';
ALTER TABLE ma_config ADD COLUMN cloud_dir VARCHAR(255) NOT NULL DEFAULT './cloudfiles' COMMENT '配置云本地存储目录';
ALTER TABLE ma_config ADD COLUMN cloud_url_prefix VARCHAR(255) NOT NULL DEFAULT '/myauth/cloud/s/' COMMENT '配置云分享链接前缀';
ALTER TABLE ma_config ADD COLUMN cloud_max_file_size_mb INT NOT NULL DEFAULT 10 COMMENT '单文件大小上限(MB)';
ALTER TABLE ma_config ADD COLUMN cloud_user_quota_mb INT NOT NULL DEFAULT 100 COMMENT '单用户存储配额(MB)';
ALTER TABLE ma_config ADD COLUMN cloud_daily_traffic_mb INT NOT NULL DEFAULT 512 COMMENT '单用户每日下载流量(MB)';
ALTER TABLE ma_config ADD COLUMN cloud_rate_limit_hour INT NOT NULL DEFAULT 300 COMMENT '单用户/单IP每小时请求上限';
ALTER TABLE ma_config ADD COLUMN cloud_session_ttl INT NOT NULL DEFAULT 7200 COMMENT '配置云登录会话有效期(秒)';
ALTER TABLE ma_config ADD COLUMN cloud_ticket_ttl INT NOT NULL DEFAULT 600 COMMENT '配置云下载票据有效期(秒)';

-- ---------------------------------------------------------------------------
-- 管理端菜单：配置云审核（幂等写入；挂在侧边栏 IA 的「日志与审计 → 内容审核」下）
-- ---------------------------------------------------------------------------
INSERT IGNORE INTO ma_menu (id, parent_id, level, sort, type, path, title, icon, description)
VALUES ('a7f3c2d1-9e64-4b8a-9f21-6d0e5c8b4a11',
        'e5f6a7b8-c9d0-4e12-8f34-000000000103', 3, 1, 2,
        '/SystemManage/CloudAudit/List', '配置云审核', 'audit', '审核配置云上传文件与下载申请');

-- 超级管理员角色授权：若 meun_ids 中尚无以下 id，则逐个追加（按需手动执行）
-- 侧边栏 IA 的完整迁移（含所有角色与菜单重挂载）请执行 doc/migration_sidebar_ia_2026-12-16.sql
-- UPDATE ma_role SET meun_ids = JSON_ARRAY_APPEND(IFNULL(meun_ids, '[]'), '$', 'e5f6a7b8-c9d0-4e12-8f34-000000000101')
--   WHERE id = 1 AND JSON_VALID(IFNULL(meun_ids, '[]'))
--   AND NOT JSON_CONTAINS(IFNULL(meun_ids, '[]'), '"e5f6a7b8-c9d0-4e12-8f34-000000000101"');
-- UPDATE ma_role SET meun_ids = JSON_ARRAY_APPEND(IFNULL(meun_ids, '[]'), '$', 'e5f6a7b8-c9d0-4e12-8f34-000000000102')
--   WHERE id = 1 AND JSON_VALID(IFNULL(meun_ids, '[]'))
--   AND NOT JSON_CONTAINS(IFNULL(meun_ids, '[]'), '"e5f6a7b8-c9d0-4e12-8f34-000000000102"');
-- UPDATE ma_role SET meun_ids = JSON_ARRAY_APPEND(IFNULL(meun_ids, '[]'), '$', 'e5f6a7b8-c9d0-4e12-8f34-000000000103')
--   WHERE id = 1 AND JSON_VALID(IFNULL(meun_ids, '[]'))
--   AND NOT JSON_CONTAINS(IFNULL(meun_ids, '[]'), '"e5f6a7b8-c9d0-4e12-8f34-000000000103"');
-- UPDATE ma_role SET meun_ids = JSON_ARRAY_APPEND(IFNULL(meun_ids, '[]'), '$', 'e5f6a7b8-c9d0-4e12-8f34-000000000104')
--   WHERE id = 1 AND JSON_VALID(IFNULL(meun_ids, '[]'))
--   AND NOT JSON_CONTAINS(IFNULL(meun_ids, '[]'), '"e5f6a7b8-c9d0-4e12-8f34-000000000104"');
-- UPDATE ma_role SET meun_ids = JSON_ARRAY_APPEND(IFNULL(meun_ids, '[]'), '$', 'e5f6a7b8-c9d0-4e12-8f34-000000000105')
--   WHERE id = 1 AND JSON_VALID(IFNULL(meun_ids, '[]'))
--   AND NOT JSON_CONTAINS(IFNULL(meun_ids, '[]'), '"e5f6a7b8-c9d0-4e12-8f34-000000000105"');
-- UPDATE ma_role SET meun_ids = JSON_ARRAY_APPEND(IFNULL(meun_ids, '[]'), '$', 'a7f3c2d1-9e64-4b8a-9f21-6d0e5c8b4a11')
--   WHERE id = 1 AND JSON_VALID(IFNULL(meun_ids, '[]'))
--   AND NOT JSON_CONTAINS(IFNULL(meun_ids, '[]'), '"a7f3c2d1-9e64-4b8a-9f21-6d0e5c8b4a11"');

-- ---------------------------------------------------------------------------
-- 部署说明
-- 1. 所有配置在后台「系统设置 → 基础配置 → 系统参数 → 配置云」修改，保存即生效，无需改 GitHub Secret。
-- 2. 文件默认落在 Java 进程工作目录 ./cloudfiles；线上建议填 jar 外部绝对路径，避免部署覆盖。
-- 3. Nginx 需允许上传与流式下载：
--      client_max_body_size 1024m;
--      proxy_read_timeout 600s;
--      proxy_send_timeout 600s;
--      proxy_buffering off;
-- 4. 用户配置中心公开页：{站点根}/#/Cloud/config?skey=xxx。
-- ---------------------------------------------------------------------------

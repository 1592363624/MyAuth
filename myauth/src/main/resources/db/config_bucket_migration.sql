-- ===========================================================================
-- 配置桶模块迁移脚本（MySQL 8 / MariaDB，幂等可重复执行）
-- 程序启动时会自动建表补列；数据库账号无 DDL 权限时手动执行本脚本。
-- 本模块替代旧的 ma_user_reply* 三表；旧表可保留作历史，确认无用后再手工 DROP。
-- ===========================================================================

CREATE TABLE IF NOT EXISTS ma_site_user (
  id INT NOT NULL AUTO_INCREMENT,
  username VARCHAR(64) NOT NULL COMMENT '网站登录账号',
  pass_hash VARCHAR(64) NOT NULL COMMENT 'MD5(salt+密码)',
  salt VARCHAR(32) NOT NULL,
  nickname VARCHAR(64) NOT NULL DEFAULT '',
  email VARCHAR(128) NOT NULL DEFAULT '',
  phone VARCHAR(32) NOT NULL DEFAULT '',
  status TINYINT NOT NULL DEFAULT 1 COMMENT '0=禁用 1=正常',
  last_ip VARCHAR(64) NOT NULL DEFAULT '',
  last_time INT NOT NULL DEFAULT 0,
  add_time INT NOT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_site_user_username (username),
  KEY idx_site_user_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='配置桶网站账号';

CREATE TABLE IF NOT EXISTS ma_site_user_bind (
  id INT NOT NULL AUTO_INCREMENT,
  site_user_id INT NOT NULL COMMENT 'ma_site_user.id',
  from_soft_id INT NOT NULL COMMENT 'ma_soft.id',
  user_account VARCHAR(255) NOT NULL COMMENT '软件账号',
  add_time INT NOT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_site_bind (site_user_id, from_soft_id, user_account),
  KEY idx_site_bind_soft (from_soft_id, user_account)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='网站账号与软件账号绑定关系';

CREATE TABLE IF NOT EXISTS ma_config_bucket (
  id INT NOT NULL AUTO_INCREMENT,
  name VARCHAR(128) NOT NULL COMMENT '配置桶名称',
  content MEDIUMTEXT NULL COMMENT '配置内容（文本或 JSON）',
  content_type VARCHAR(16) NOT NULL DEFAULT 'json' COMMENT 'text=纯文本 json=JSON',
  description VARCHAR(512) NOT NULL DEFAULT '',
  status TINYINT NOT NULL DEFAULT 1 COMMENT '0=停用 1=正常',
  created_by VARCHAR(64) NOT NULL DEFAULT '' COMMENT '创建者账号',
  add_time INT NOT NULL,
  upd_time INT NOT NULL,
  PRIMARY KEY (id),
  KEY idx_bucket_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='配置桶（管理员创建的配置文档）';

CREATE TABLE IF NOT EXISTS ma_config_bucket_member (
  id INT NOT NULL AUTO_INCREMENT,
  bucket_id INT NOT NULL COMMENT 'ma_config_bucket.id',
  account_type VARCHAR(16) NOT NULL COMMENT 'site=网站账号 admin=管理员账号 soft=软件账号',
  site_user_id INT NOT NULL DEFAULT 0 COMMENT '账号id（site=ma_site_user.id，admin=ma_admin.id）',
  from_soft_id INT NOT NULL DEFAULT 0 COMMENT '软件id（account_type=soft）',
  user_account VARCHAR(255) NOT NULL DEFAULT '' COMMENT '软件账号（account_type=soft）',
  permission TINYINT NOT NULL DEFAULT 1 COMMENT '1=只读 2=可编辑 3=可管理成员与Key',
  status TINYINT NOT NULL DEFAULT 1 COMMENT '0=移除 1=有效',
  add_time INT NOT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_bucket_member (bucket_id, account_type, site_user_id, from_soft_id, user_account),
  KEY idx_bucket_member_account (account_type, site_user_id, from_soft_id, user_account, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='配置桶成员授权';

CREATE TABLE IF NOT EXISTS ma_config_bucket_key (
  id INT NOT NULL AUTO_INCREMENT,
  bucket_id INT NOT NULL COMMENT 'ma_config_bucket.id',
  config_key VARCHAR(64) NOT NULL COMMENT '公开配置 Key',
  name VARCHAR(128) NOT NULL DEFAULT '',
  can_write TINYINT NOT NULL DEFAULT 0 COMMENT '0=只读 1=可读写',
  status TINYINT NOT NULL DEFAULT 1 COMMENT '0=已撤销 1=有效',
  expire_time BIGINT NOT NULL DEFAULT -1 COMMENT '-1=永不过期，其他为Unix秒',
  use_count BIGINT NOT NULL DEFAULT 0,
  last_use_time INT NOT NULL DEFAULT 0,
  add_time INT NOT NULL,
  created_by VARCHAR(64) NOT NULL DEFAULT '',
  PRIMARY KEY (id),
  UNIQUE KEY uk_bucket_key (config_key),
  KEY idx_bucket_key_bucket (bucket_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='配置桶公开读取 Key';

CREATE TABLE IF NOT EXISTS ma_config_bucket_log (
  id BIGINT NOT NULL AUTO_INCREMENT,
  bucket_id INT NOT NULL DEFAULT 0,
  account_type VARCHAR(16) NOT NULL DEFAULT '',
  account_key VARCHAR(255) NOT NULL DEFAULT '',
  action VARCHAR(32) NOT NULL,
  ip VARCHAR(64) NOT NULL DEFAULT '',
  detail VARCHAR(512) NOT NULL DEFAULT '',
  add_time INT NOT NULL,
  PRIMARY KEY (id),
  KEY idx_bucket_log_bucket (bucket_id, add_time),
  KEY idx_bucket_log_time (add_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='配置桶访问与审计日志';

-- ma_config 运行参数（幂等）
SET @c = (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND LOWER(TABLE_NAME) = 'ma_config' AND LOWER(COLUMN_NAME) = 'bucket_enabled');
SET @s = IF(@c = 0, 'ALTER TABLE ma_config ADD COLUMN bucket_enabled TINYINT NOT NULL DEFAULT 1 COMMENT ''配置桶总开关：0=关闭 1=开启''', 'SELECT 1');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;

SET @c = (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND LOWER(TABLE_NAME) = 'ma_config' AND LOWER(COLUMN_NAME) = 'bucket_session_ttl');
SET @s = IF(@c = 0, 'ALTER TABLE ma_config ADD COLUMN bucket_session_ttl INT NOT NULL DEFAULT 7200 COMMENT ''配置桶登录会话有效期(秒)''', 'SELECT 1');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;

SET @c = (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND LOWER(TABLE_NAME) = 'ma_config' AND LOWER(COLUMN_NAME) = 'bucket_rate_limit_hour');
SET @s = IF(@c = 0, 'ALTER TABLE ma_config ADD COLUMN bucket_rate_limit_hour INT NOT NULL DEFAULT 300 COMMENT ''配置桶每小时请求上限''', 'SELECT 1');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;

SET @c = (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND LOWER(TABLE_NAME) = 'ma_config_bucket_key' AND LOWER(COLUMN_NAME) = 'can_write');
SET @s = IF(@c = 0, 'ALTER TABLE ma_config_bucket_key ADD COLUMN can_write TINYINT NOT NULL DEFAULT 0 COMMENT ''0=只读 1=可读写''', 'SELECT 1');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;

-- 管理端菜单：应用与用户 → 配置桶管理
INSERT IGNORE INTO ma_menu (id, parent_id, level, sort, type, path, title, icon, description)
VALUES ('d5e6f7a8-2913-4ca4-bf85-000000000301', '30633357-dd12-415e-8631-660e2aa6b9ad', 2, 6, 2,
        '/SystemManage/ConfigBucket/List', '配置桶管理', 'database', '创建配置桶并分配给账号');

UPDATE ma_role
SET meun_ids = JSON_ARRAY_APPEND(IFNULL(meun_ids, '[]'), '$', 'd5e6f7a8-2913-4ca4-bf85-000000000301')
WHERE id = 1
  AND JSON_VALID(IFNULL(meun_ids, '[]'))
  AND NOT JSON_CONTAINS(IFNULL(meun_ids, '[]'), '"d5e6f7a8-2913-4ca4-bf85-000000000301"');

-- 旧模块表（确认不需要后手工执行）：
-- DROP TABLE IF EXISTS ma_user_reply;
-- DROP TABLE IF EXISTS ma_user_reply_key;
-- DROP TABLE IF EXISTS ma_user_reply_log;

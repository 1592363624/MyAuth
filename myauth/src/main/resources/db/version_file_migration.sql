-- ============================================================================
-- 版本安装包 + 下载统计 + 下载登录验证 迁移脚本
--
-- 服务启动时会自动完成以下 DDL（幂等，失败仅告警不阻塞启动）；
-- 数据库账号无 DDL 权限时，请手动在 MyAuth 服务端连接的 MySQL 库执行本文件。
--
-- 包含：
--   1. ma_version_file          版本安装包元数据（一个版本最多一个安装包）
--   2. ma_version_download_log  下载明细日志（汇总统计的唯一数据源）
--   3. ma_soft.download_auth    下载验证：0=公开下载，1=需终端用户登录后下载
-- ============================================================================

CREATE TABLE IF NOT EXISTS ma_version_file (
  id              INT          NOT NULL AUTO_INCREMENT,
  from_soft_id    INT          NOT NULL COMMENT '对应 ma_soft.id',
  from_version_id INT          NOT NULL COMMENT '对应 ma_version.id',
  orig_name       VARCHAR(255) NOT NULL COMMENT '用户上传时的原始文件名',
  stored_name     VARCHAR(160) NOT NULL COMMENT '磁盘文件名（下载路径）',
  file_size       BIGINT       NOT NULL DEFAULT 0 COMMENT '文件大小(字节)',
  sha256          VARCHAR(64)  NULL COMMENT '文件SHA-256',
  add_time        INT          NOT NULL COMMENT '上传时间(秒)',
  PRIMARY KEY (id),
  UNIQUE KEY uk_version (from_version_id),
  UNIQUE KEY uk_stored_name (stored_name),
  KEY idx_soft (from_soft_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='版本安装包';

CREATE TABLE IF NOT EXISTS ma_version_download_log (
  id              INT          NOT NULL AUTO_INCREMENT,
  from_soft_id    INT          NOT NULL COMMENT '对应 ma_soft.id',
  from_version_id INT          NOT NULL COMMENT '对应 ma_version.id',
  stored_name     VARCHAR(160) NOT NULL COMMENT '下载的文件名',
  user_account    VARCHAR(255) NULL COMMENT '登录下载的账号（公开下载为空）',
  ip              VARCHAR(64)  NULL COMMENT '下载者IP',
  add_time        INT          NOT NULL COMMENT '下载时间(秒)',
  PRIMARY KEY (id),
  KEY idx_version_time (from_version_id, add_time),
  KEY idx_soft_time (from_soft_id, add_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='版本安装包下载日志';

-- ----------------------------------------------------------------------------
-- 手动补充列（先查询确认不存在再执行，MySQL 不支持 ADD COLUMN IF NOT EXISTS）
--
-- ma_soft.download_auth：
-- ALTER TABLE ma_soft ADD COLUMN download_auth TINYINT NOT NULL DEFAULT 0
--   COMMENT '下载验证：0=公开下载，1=需终端用户登录';
--
-- ma_config 下载设置（非密钥，后台「系统设置 → 安装包下载设置」维护）：
-- ALTER TABLE ma_config ADD COLUMN dl_dir VARCHAR(255) NOT NULL DEFAULT './files' COMMENT '安装包本地存储目录';
-- ALTER TABLE ma_config ADD COLUMN dl_url_prefix VARCHAR(255) NOT NULL DEFAULT '/myauth/dl/file/' COMMENT '安装包下载接口前缀';
-- ALTER TABLE ma_config ADD COLUMN dl_page_base VARCHAR(255) NOT NULL DEFAULT '/' COMMENT '公开下载页站点根地址前缀';
-- ALTER TABLE ma_config ADD COLUMN dl_ticket_ttl INT NOT NULL DEFAULT 3600 COMMENT '登录下载票据有效期(秒)';
-- ----------------------------------------------------------------------------

-- 部署说明：
-- 1. 下载相关配置（存储目录 / 下载接口前缀 / 下载页地址 / 票据有效期）在后台
--    「系统管理 → 系统设置 → 安装包下载设置」修改，保存即生效；不需要改 GitHub Secret。
--    GitHub Secret BACKEND_CONFIG_YML 只保留密钥/环境配置（DB、Redis、邮件、genKey、profiles.active 等）。
-- 2. 上传大小限制默认 1024MB 已内置 jar；如需覆盖，在已有 spring 节点下追加：
--      spring:
--        servlet:
--          multipart:
--            max-file-size: 1024MB
--            max-request-size: 1024MB
-- 3. Nginx：下载走已有 /myauth/ 反向代理，不再需要 /download/ 静态目录；
--    上传/下载大文件需放开：
--      client_max_body_size 1024m;
--      proxy_read_timeout 600s;
--      proxy_send_timeout 600s;
--      proxy_buffering off;

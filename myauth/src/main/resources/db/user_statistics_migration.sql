-- 用户画像统计表（启动程序会自动执行；无 DDL 权限时手动执行本文件）
CREATE TABLE IF NOT EXISTS ma_user_login_session (
  id BIGINT NOT NULL AUTO_INCREMENT,
  from_soft_id INT NOT NULL COMMENT '所属软件ID',
  from_user_id INT NULL COMMENT 'ma_user.id',
  user_name VARCHAR(255) NOT NULL COMMENT '软件用户账号',
  token_hash VARCHAR(64) NOT NULL COMMENT '登录token的SHA-256，避免存储明文',
  login_time INT NOT NULL COMMENT '登录时间戳(秒)',
  last_active_time INT NOT NULL COMMENT '最后心跳时间戳(秒)',
  logout_time INT NULL COMMENT '主动离线时间戳(秒)',
  online_seconds BIGINT NOT NULL DEFAULT 0 COMMENT '已累计在线秒数',
  ip VARCHAR(64) NULL,
  device_info VARCHAR(255) NULL,
  device_code VARCHAR(255) NULL,
  from_ver_id INT NULL,
  end_reason VARCHAR(32) NOT NULL DEFAULT '',
  PRIMARY KEY (id),
  UNIQUE KEY uk_user_session_token (from_soft_id, token_hash),
  KEY idx_user_session_user (from_soft_id, user_name, login_time),
  KEY idx_user_session_active (last_active_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='软件用户登录会话与在线时长';

CREATE TABLE IF NOT EXISTS ma_user_daily_stat (
  id BIGINT NOT NULL AUTO_INCREMENT,
  stat_date DATE NOT NULL COMMENT '统计日期',
  from_soft_id INT NOT NULL,
  user_name VARCHAR(255) NOT NULL,
  login_count INT NOT NULL DEFAULT 0 COMMENT '当日登录次数',
  online_seconds BIGINT NOT NULL DEFAULT 0 COMMENT '当日在线秒数',
  last_active_time INT NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_user_daily_stat (stat_date, from_soft_id, user_name),
  KEY idx_user_daily_date (stat_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='软件用户每日活跃与在线时长';

package cn.daenx.myauth.cloud;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * 配置云模块数据库自动迁移。
 *
 * 与版本安装包模块保持同一策略：启动时幂等建表/补列，失败只记日志不阻塞启动；
 * 数据库账号无 DDL 权限时手动执行 resources/db/cloud_storage_migration.sql。
 *
 * @author Shell
 */
@Slf4j
@Service
public class CloudSchemaService {

    @Resource
    private JdbcTemplate jdbcTemplate;

    /** ma_cloud_file 公开共享扩展字段是否就绪（缺失时配置云接口返回明确迁移提示） */
    private volatile boolean fileSchemaReady = false;

    public boolean isFileSchemaReady() {
        return fileSchemaReady;
    }

    @PostConstruct
    public void initSchema() {
        createTable("ma_cloud_file",
                "id INT NOT NULL AUTO_INCREMENT," +
                        "from_soft_id INT NOT NULL COMMENT '对应 ma_soft.id'," +
                        "space_id INT NOT NULL DEFAULT 0 COMMENT '0=个人空间，>0=共享空间 ma_cloud_space.id'," +
                        "owner_user VARCHAR(255) NOT NULL COMMENT '上传者账号（软件用户）'," +
                        "orig_name VARCHAR(255) NOT NULL COMMENT '原始文件名'," +
                        "stored_name VARCHAR(160) NOT NULL COMMENT '磁盘文件名'," +
                        "file_size BIGINT NOT NULL DEFAULT 0 COMMENT '文件大小(字节)'," +
                        "sha256 VARCHAR(64) NULL COMMENT 'SHA-256'," +
                        "content_type VARCHAR(128) NULL COMMENT 'Content-Type'," +
                        "description VARCHAR(512) NULL COMMENT '资料说明'," +
                        "category VARCHAR(32) NOT NULL DEFAULT '' COMMENT '文件分类（如 boss_template）'," +
                        "is_public TINYINT NOT NULL DEFAULT 0 COMMENT '是否公开给同软件用户：0=否 1=是'," +
                        "title VARCHAR(255) NOT NULL DEFAULT '' COMMENT '展示标题'," +
                        "meta_json MEDIUMTEXT NULL COMMENT '扩展元数据 JSON'," +
                        "audit_status TINYINT NOT NULL DEFAULT 0 COMMENT '0=免审 1=待审核 2=通过 3=拒绝'," +
                        "audit_remark VARCHAR(255) NULL COMMENT '审核备注'," +
                        "status TINYINT NOT NULL DEFAULT 1 COMMENT '0=已删除 1=正常'," +
                        "uploader_ip VARCHAR(64) NULL," +
                        "add_time INT NOT NULL," +
                        "PRIMARY KEY (id)," +
                        "UNIQUE KEY uk_cloud_stored_name (stored_name)," +
                        "KEY idx_cloud_file_owner (from_soft_id, owner_user, status)," +
                        "KEY idx_cloud_file_space (space_id, status)," +
                        "KEY idx_cloud_file_public (from_soft_id, is_public, category, status)," +
                        "KEY idx_cloud_file_audit (audit_status)",
                "用户配置文件元数据");

        createTable("ma_cloud_space",
                "id INT NOT NULL AUTO_INCREMENT," +
                        "from_soft_id INT NOT NULL COMMENT '对应 ma_soft.id'," +
                        "owner_user VARCHAR(255) NOT NULL COMMENT '创建者账号'," +
                        "name VARCHAR(128) NOT NULL COMMENT '共享空间名称'," +
                        "description VARCHAR(512) NULL," +
                        "status TINYINT NOT NULL DEFAULT 1 COMMENT '0=停用 1=正常'," +
                        "add_time INT NOT NULL," +
                        "PRIMARY KEY (id)," +
                        "KEY idx_cloud_space_owner (from_soft_id, owner_user, status)",
                "配置云共享空间（资料入口）");

        createTable("ma_cloud_grant",
                "id INT NOT NULL AUTO_INCREMENT," +
                        "from_soft_id INT NOT NULL," +
                        "space_id INT NOT NULL COMMENT '对应 ma_cloud_space.id'," +
                        "grantee_user VARCHAR(255) NOT NULL COMMENT '被授权账号'," +
                        "permission TINYINT NOT NULL DEFAULT 1 COMMENT '按位：1=下载 2=上传 3=两者'," +
                        "expire_time INT NOT NULL DEFAULT -1 COMMENT '-1=永久，其他为Unix秒'," +
                        "status TINYINT NOT NULL DEFAULT 1 COMMENT '0=撤销 1=有效'," +
                        "add_time INT NOT NULL," +
                        "PRIMARY KEY (id)," +
                        "UNIQUE KEY uk_cloud_grant (space_id, grantee_user)," +
                        "KEY idx_cloud_grant_user (from_soft_id, grantee_user, status)",
                "配置云共享空间授权");

        createTable("ma_cloud_share",
                "id INT NOT NULL AUTO_INCREMENT," +
                        "from_soft_id INT NOT NULL," +
                        "file_id INT NOT NULL COMMENT '对应 ma_cloud_file.id'," +
                        "owner_user VARCHAR(255) NOT NULL," +
                        "share_token VARCHAR(64) NOT NULL COMMENT '分享链接令牌'," +
                        "expire_time INT NOT NULL DEFAULT -1 COMMENT '-1=永不过期'," +
                        "max_downloads INT NOT NULL DEFAULT -1 COMMENT '-1=不限次数'," +
                        "download_count INT NOT NULL DEFAULT 0," +
                        "status TINYINT NOT NULL DEFAULT 1 COMMENT '1=启用 0=停用 2=待审核 3=拒绝'," +
                        "add_time INT NOT NULL," +
                        "PRIMARY KEY (id)," +
                        "UNIQUE KEY uk_cloud_share_token (share_token)," +
                        "KEY idx_cloud_share_file (file_id, status)",
                "配置云下载分享链接");

        createTable("ma_cloud_download_request",
                "id INT NOT NULL AUTO_INCREMENT," +
                        "from_soft_id INT NOT NULL," +
                        "file_id INT NOT NULL," +
                        "user_account VARCHAR(255) NOT NULL," +
                        "status TINYINT NOT NULL DEFAULT 1 COMMENT '1=待审核 2=通过 3=拒绝'," +
                        "ticket VARCHAR(128) NULL," +
                        "expire_time INT NOT NULL DEFAULT 0," +
                        "audit_remark VARCHAR(255) NULL," +
                        "add_time INT NOT NULL," +
                        "PRIMARY KEY (id)," +
                        "KEY idx_cloud_req_user (from_soft_id, user_account, status)",
                "配置云下载审核申请");

        createTable("ma_cloud_access_log",
                "id BIGINT NOT NULL AUTO_INCREMENT," +
                        "from_soft_id INT NOT NULL," +
                        "user_account VARCHAR(255) NULL," +
                        "action VARCHAR(32) NOT NULL COMMENT 'upload/download/share/grant/audit/deny'," +
                        "file_id INT NULL," +
                        "bytes BIGINT NOT NULL DEFAULT 0," +
                        "ip VARCHAR(64) NULL," +
                        "detail VARCHAR(512) NULL," +
                        "add_time INT NOT NULL," +
                        "PRIMARY KEY (id)," +
                        "KEY idx_cloud_log_time (add_time)," +
                        "KEY idx_cloud_log_user (from_soft_id, user_account, add_time)",
                "配置云访问与审计日志");

        addConfigColumns();
        addFileColumns();
        fileSchemaReady = checkFileSchemaReady();
        seedMenus();
        log.info("配置云模块数据库结构已就绪（表 6 张，配置项 11 项）");
    }

    /** 校验公开共享扩展字段是否全部存在（老库无 DDL 权限时用于给出明确提示） */
    private boolean checkFileSchemaReady() {
        try {
            Integer cnt = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() " +
                            "AND LOWER(TABLE_NAME) = 'ma_cloud_file' " +
                            "AND LOWER(COLUMN_NAME) IN ('category', 'is_public', 'title', 'meta_json')",
                    Integer.class);
            boolean ready = cnt != null && cnt >= 4;
            if (!ready) {
                log.error("配置云数据表 ma_cloud_file 缺少公开共享字段（category/is_public/title/meta_json），" +
                        "请在 MyAuth 数据库手动执行 db/cloud_storage_migration.sql");
            }
            return ready;
        } catch (Exception e) {
            log.warn("检查配置云数据表字段失败: {}", e.getMessage());
            return false;
        }
    }

    /** 公开共享 / 分类 / 元数据列（老库自动补齐，幂等） */
    private void addFileColumns() {
        addColumnIfMissing("ma_cloud_file", "category",
                "VARCHAR(32) NOT NULL DEFAULT '' COMMENT '文件分类（如 boss_template）'");
        addColumnIfMissing("ma_cloud_file", "is_public",
                "TINYINT NOT NULL DEFAULT 0 COMMENT '是否公开给同软件用户：0=否 1=是'");
        addColumnIfMissing("ma_cloud_file", "title",
                "VARCHAR(255) NOT NULL DEFAULT '' COMMENT '展示标题'");
        addColumnIfMissing("ma_cloud_file", "meta_json",
                "MEDIUMTEXT NULL COMMENT '扩展元数据 JSON'");
        addIndexIfMissing("ma_cloud_file", "idx_cloud_file_public",
                "(from_soft_id, is_public, category, status)");
    }

    private void addIndexIfMissing(String table, String indexName, String columns) {
        try {
            Integer cnt = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() " +
                            "AND LOWER(TABLE_NAME) = ? AND LOWER(INDEX_NAME) = ?",
                    Integer.class, table, indexName);
            if (cnt == null || cnt == 0) {
                jdbcTemplate.execute("ALTER TABLE " + table + " ADD INDEX " + indexName + " " + columns);
                log.info("已为 {} 增加索引 {}", table, indexName);
            }
        } catch (Exception e) {
            log.warn("检查/新增 {}.{} 索引失败: {}", table, indexName, e.getMessage());
        }
    }

    private void createTable(String table, String columns, String comment) {
        try {
            jdbcTemplate.execute("CREATE TABLE IF NOT EXISTS " + table + " (" + columns +
                    ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='" + comment + "'");
        } catch (Exception e) {
            log.warn("自动建表 {} 失败（可能数据库账号无 DDL 权限），请手动执行 db/cloud_storage_migration.sql: {}",
                    table, e.getMessage());
        }
    }

    private void addConfigColumns() {
        addColumnIfMissing("ma_config", "cloud_enabled",
                "TINYINT NOT NULL DEFAULT 1 COMMENT '配置云总开关：0=关闭 1=开启'");
        addColumnIfMissing("ma_config", "cloud_upload_audit",
                "TINYINT NOT NULL DEFAULT 0 COMMENT '配置云上传是否需审核：0=否 1=是'");
        addColumnIfMissing("ma_config", "cloud_download_audit",
                "TINYINT NOT NULL DEFAULT 0 COMMENT '配置云下载是否需审核：0=否 1=是'");
        addColumnIfMissing("ma_config", "cloud_dir",
                "VARCHAR(255) NOT NULL DEFAULT './cloudfiles' COMMENT '配置云本地存储目录'");
        addColumnIfMissing("ma_config", "cloud_url_prefix",
                "VARCHAR(255) NOT NULL DEFAULT '/myauth/cloud/s/' COMMENT '配置云分享链接前缀'");
        addColumnIfMissing("ma_config", "cloud_max_file_size_mb",
                "INT NOT NULL DEFAULT 10 COMMENT '配置云单文件大小上限(MB)'");
        addColumnIfMissing("ma_config", "cloud_user_quota_mb",
                "INT NOT NULL DEFAULT 100 COMMENT '配置云单用户存储配额(MB)'");
        addColumnIfMissing("ma_config", "cloud_daily_traffic_mb",
                "INT NOT NULL DEFAULT 512 COMMENT '配置云单用户每日下载流量(MB)'");
        addColumnIfMissing("ma_config", "cloud_rate_limit_hour",
                "INT NOT NULL DEFAULT 300 COMMENT '配置云单用户/单IP每小时请求上限'");
        addColumnIfMissing("ma_config", "cloud_session_ttl",
                "INT NOT NULL DEFAULT 7200 COMMENT '配置云登录会话有效期(秒)'");
        addColumnIfMissing("ma_config", "cloud_ticket_ttl",
                "INT NOT NULL DEFAULT 600 COMMENT '配置云下载票据有效期(秒)'");
    }

    private void addColumnIfMissing(String table, String column, String ddl) {
        try {
            Integer cnt = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() " +
                            "AND LOWER(TABLE_NAME) = ? AND LOWER(COLUMN_NAME) = ?",
                    Integer.class, table, column);
            if (cnt == null || cnt == 0) {
                jdbcTemplate.execute("ALTER TABLE " + table + " ADD COLUMN " + column + " " + ddl);
                log.info("已为 {} 增加 {} 列", table, column);
            }
        } catch (Exception e) {
            log.warn("检查/新增 {}.{} 列失败: {}", table, column, e.getMessage());
        }
    }

    /** 幂等写入管理端审核菜单，并补进超级管理员角色的菜单列表 */
    private void seedMenus() {
        try {
            jdbcTemplate.update("INSERT IGNORE INTO ma_menu (id, parent_id, level, sort, type, path, title, icon, description) " +
                            "VALUES (?, '43767678-01c5-4b54-bfac-e108b6ceb32a', 2, 11, 2, " +
                            "'/SystemManage/CloudAudit/List', '配置云审核', 'audit', '审核配置云上传文件与下载申请')",
                    CloudEnums.AUDIT_MENU_ID);

            String menuIds = jdbcTemplate.queryForObject(
                    "SELECT meun_ids FROM ma_role WHERE id = 1", String.class);
            if (menuIds != null && !menuIds.contains(CloudEnums.AUDIT_MENU_ID)) {
                String updated = menuIds.endsWith("]")
                        ? menuIds.substring(0, menuIds.length() - 1) + ",\"" + CloudEnums.AUDIT_MENU_ID + "\"]"
                        : "[\"" + CloudEnums.AUDIT_MENU_ID + "\"]";
                jdbcTemplate.update("UPDATE ma_role SET meun_ids = ? WHERE id = 1", updated);
                log.info("已为超级管理员角色补充配置云审核菜单权限");
            }
        } catch (Exception e) {
            log.warn("初始化配置云菜单失败（可在菜单管理中手动新增）: {}", e.getMessage());
        }
    }
}

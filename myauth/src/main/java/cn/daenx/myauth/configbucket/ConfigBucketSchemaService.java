package cn.daenx.myauth.configbucket;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * 配置桶模块数据库自动迁移。
 *
 * 与配置云保持同一策略：启动时幂等建表/补列/补菜单，失败只记日志不阻塞启动；
 * 数据库账号无 DDL 权限时手动执行 resources/db/config_bucket_migration.sql。
 *
 * @author Shell
 */
@Slf4j
@Service
public class ConfigBucketSchemaService {

    /** 管理端菜单：挂在「应用与用户」一级目录下 */
    public static final String ADMIN_MENU_ID = "d5e6f7a8-2913-4ca4-bf85-000000000301";
    public static final String ADMIN_MENU_PARENT_ID = "30633357-dd12-415e-8631-660e2aa6b9ad";

    @Resource
    private JdbcTemplate jdbcTemplate;

    private volatile boolean ready = false;

    public boolean isReady() {
        return ready;
    }

    @PostConstruct
    public void initSchema() {
        createTable("ma_site_user",
                "id INT NOT NULL AUTO_INCREMENT," +
                        "username VARCHAR(64) NOT NULL COMMENT '网站登录账号'," +
                        "pass_hash VARCHAR(64) NOT NULL COMMENT 'MD5(salt+密码)'," +
                        "salt VARCHAR(32) NOT NULL," +
                        "nickname VARCHAR(64) NOT NULL DEFAULT ''," +
                        "email VARCHAR(128) NOT NULL DEFAULT ''," +
                        "phone VARCHAR(32) NOT NULL DEFAULT ''," +
                        "status TINYINT NOT NULL DEFAULT 1 COMMENT '0=禁用 1=正常'," +
                        "last_ip VARCHAR(64) NOT NULL DEFAULT ''," +
                        "last_time INT NOT NULL DEFAULT 0," +
                        "add_time INT NOT NULL," +
                        "PRIMARY KEY (id)," +
                        "UNIQUE KEY uk_site_user_username (username)," +
                        "KEY idx_site_user_status (status)",
                "配置桶网站账号");

        createTable("ma_site_user_bind",
                "id INT NOT NULL AUTO_INCREMENT," +
                        "site_user_id INT NOT NULL COMMENT 'ma_site_user.id'," +
                        "from_soft_id INT NOT NULL COMMENT 'ma_soft.id'," +
                        "user_account VARCHAR(255) NOT NULL COMMENT '软件账号'," +
                        "add_time INT NOT NULL," +
                        "PRIMARY KEY (id)," +
                        "UNIQUE KEY uk_site_bind (site_user_id, from_soft_id, user_account)," +
                        "KEY idx_site_bind_soft (from_soft_id, user_account)",
                "网站账号与软件账号绑定关系");

        createTable("ma_config_bucket",
                "id INT NOT NULL AUTO_INCREMENT," +
                        "name VARCHAR(128) NOT NULL COMMENT '配置桶名称'," +
                        "content MEDIUMTEXT NULL COMMENT '配置内容（文本或 JSON）'," +
                        "content_type VARCHAR(16) NOT NULL DEFAULT 'json' COMMENT 'text=纯文本 json=JSON'," +
                        "description VARCHAR(512) NOT NULL DEFAULT ''," +
                        "status TINYINT NOT NULL DEFAULT 1 COMMENT '0=停用 1=正常'," +
                        "created_by VARCHAR(64) NOT NULL DEFAULT '' COMMENT '创建者账号'," +
                        "add_time INT NOT NULL," +
                        "upd_time INT NOT NULL," +
                        "PRIMARY KEY (id)," +
                        "KEY idx_bucket_status (status)",
                "配置桶（管理员创建的配置文档）");

        createTable("ma_config_bucket_member",
                "id INT NOT NULL AUTO_INCREMENT," +
                        "bucket_id INT NOT NULL COMMENT 'ma_config_bucket.id'," +
                        "account_type VARCHAR(16) NOT NULL COMMENT 'site=网站账号 admin=管理员账号 soft=软件账号'," +
                        "site_user_id INT NOT NULL DEFAULT 0 COMMENT '账号id（site=ma_site_user.id，admin=ma_admin.id）'," +
                        "from_soft_id INT NOT NULL DEFAULT 0 COMMENT '软件id（account_type=soft）'," +
                        "user_account VARCHAR(255) NOT NULL DEFAULT '' COMMENT '软件账号（account_type=soft）'," +
                        "permission TINYINT NOT NULL DEFAULT 1 COMMENT '1=只读 2=可编辑 3=可管理成员与Key'," +
                        "status TINYINT NOT NULL DEFAULT 1 COMMENT '0=移除 1=有效'," +
                        "add_time INT NOT NULL," +
                        "PRIMARY KEY (id)," +
                        "UNIQUE KEY uk_bucket_member (bucket_id, account_type, site_user_id, from_soft_id, user_account)," +
                        "KEY idx_bucket_member_account (account_type, site_user_id, from_soft_id, user_account, status)",
                "配置桶成员授权");

        createTable("ma_config_bucket_key",
                "id INT NOT NULL AUTO_INCREMENT," +
                        "bucket_id INT NOT NULL COMMENT 'ma_config_bucket.id'," +
                        "config_key VARCHAR(64) NOT NULL COMMENT '公开配置 Key'," +
                        "name VARCHAR(128) NOT NULL DEFAULT '' COMMENT '备注名称'," +
                        "can_write TINYINT NOT NULL DEFAULT 0 COMMENT '0=只读 1=可读写'," +
                        "status TINYINT NOT NULL DEFAULT 1 COMMENT '0=已撤销 1=有效'," +
                        "expire_time BIGINT NOT NULL DEFAULT -1 COMMENT '-1=永不过期，其他为Unix秒'," +
                        "use_count BIGINT NOT NULL DEFAULT 0," +
                        "last_use_time INT NOT NULL DEFAULT 0," +
                        "add_time INT NOT NULL," +
                        "created_by VARCHAR(64) NOT NULL DEFAULT ''," +
                        "PRIMARY KEY (id)," +
                        "UNIQUE KEY uk_bucket_key (config_key)," +
                        "KEY idx_bucket_key_bucket (bucket_id, status)",
                "配置桶公开读取 Key");

        createTable("ma_config_bucket_log",
                "id BIGINT NOT NULL AUTO_INCREMENT," +
                        "bucket_id INT NOT NULL DEFAULT 0," +
                        "account_type VARCHAR(16) NOT NULL DEFAULT ''," +
                        "account_key VARCHAR(255) NOT NULL DEFAULT ''," +
                        "action VARCHAR(32) NOT NULL COMMENT 'register/login/create/upd/member_add/member_del/key_create/key_revoke/read/deny'," +
                        "ip VARCHAR(64) NOT NULL DEFAULT ''," +
                        "detail VARCHAR(512) NOT NULL DEFAULT ''," +
                        "add_time INT NOT NULL," +
                        "PRIMARY KEY (id)," +
                        "KEY idx_bucket_log_bucket (bucket_id, add_time)," +
                        "KEY idx_bucket_log_time (add_time)",
                "配置桶访问与审计日志");

        addConfigColumns();
        addColumnIfMissing("ma_config_bucket_key", "can_write",
                "TINYINT NOT NULL DEFAULT 0 COMMENT '0=只读 1=可读写'");
        seedMenu();
        ready = checkReady();
        log.info("配置桶模块数据库结构已就绪（表 6 张，配置项 3 项）");
    }

    private boolean checkReady() {
        try {
            Integer cnt = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() " +
                            "AND LOWER(TABLE_NAME) IN ('ma_site_user','ma_site_user_bind','ma_config_bucket'," +
                            "'ma_config_bucket_member','ma_config_bucket_key','ma_config_bucket_log')",
                    Integer.class);
            boolean ok = cnt != null && cnt == 6;
            if (!ok) {
                log.error("配置桶数据表缺失，请在 MyAuth 数据库执行 db/config_bucket_migration.sql");
            }
            return ok;
        } catch (Exception e) {
            log.warn("检查配置桶数据表失败: {}", e.getMessage());
            return false;
        }
    }

    private void addConfigColumns() {
        addColumnIfMissing("ma_config", "bucket_enabled",
                "TINYINT NOT NULL DEFAULT 1 COMMENT '配置桶总开关：0=关闭 1=开启'");
        addColumnIfMissing("ma_config", "bucket_session_ttl",
                "INT NOT NULL DEFAULT 7200 COMMENT '配置桶登录会话有效期(秒)'");
        addColumnIfMissing("ma_config", "bucket_rate_limit_hour",
                "INT NOT NULL DEFAULT 300 COMMENT '配置桶每小时请求上限'");
    }

    private void createTable(String table, String columns, String comment) {
        try {
            jdbcTemplate.execute("CREATE TABLE IF NOT EXISTS " + table + " (" + columns +
                    ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='" + comment + "'");
        } catch (Exception e) {
            log.warn("自动建表 {} 失败（可能数据库账号无 DDL 权限），请手动执行 db/config_bucket_migration.sql: {}",
                    table, e.getMessage());
        }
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

    private void seedMenu() {
        try {
            jdbcTemplate.update("INSERT IGNORE INTO ma_menu (id, parent_id, level, sort, type, path, title, icon, description) " +
                            "VALUES (?, ?, 2, 6, 2, " +
                            "'/SystemManage/ConfigBucket/List', '配置桶管理', 'database', '创建配置桶并分配给账号')",
                    ADMIN_MENU_ID, ADMIN_MENU_PARENT_ID);

            String menuIds = jdbcTemplate.queryForObject("SELECT meun_ids FROM ma_role WHERE id = 1", String.class);
            if (menuIds != null && !menuIds.contains(ADMIN_MENU_ID)) {
                String updated = menuIds.endsWith("]")
                        ? menuIds.substring(0, menuIds.length() - 1) + ",\"" + ADMIN_MENU_ID + "\"]"
                        : "[\"" + ADMIN_MENU_ID + "\"]";
                jdbcTemplate.update("UPDATE ma_role SET meun_ids = ? WHERE id = 1", updated);
                log.info("已为超级管理员角色补充配置桶管理菜单权限");
            }
        } catch (Exception e) {
            log.warn("初始化配置桶菜单失败（可在菜单管理中手动新增）: {}", e.getMessage());
        }
    }
}

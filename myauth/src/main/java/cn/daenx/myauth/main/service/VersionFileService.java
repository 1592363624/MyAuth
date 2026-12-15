package cn.daenx.myauth.main.service;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 版本安装包存储、下载统计与元数据服务（独立表 ma_version_file / ma_version_download_log）。
 *
 * 设计要点：
 * - 文件落盘到 jar 外部目录（系统设置「下载设置 → 存储目录」，默认 ./files），避免流水线部署覆盖上传内容；
 * - 磁盘文件名 = 清理后的版本号 + 随机后缀 + 原扩展名，避免中文/路径穿越/重名覆盖；
 * - 下载统一走后端接口（系统设置「下载接口前缀」，默认 /myauth/dl/file/），由后端完成鉴权与计数，
 *   因此支持按软件配置「公开下载 / 需终端用户登录下载」；
 * - 存储目录、链接前缀、下载页地址、票据有效期均来自系统设置 ma_config，非密钥不走 GitHub Secret；
 * - 下载次数等统计来自 ma_version_download_log 明细表聚合，单一数据源，不做冗余计数列；
 * - 与 FeatureSignKeyService 一样用 JdbcTemplate 并在启动时幂等建表/补列，
 *   DDL 权限不足时回退到手动执行 db/version_file_migration.sql。
 *
 * @author Shell
 */
@Slf4j
@Service
public class VersionFileService {

    @Resource
    private JdbcTemplate jdbcTemplate;
    @Resource
    private DownloadSettingsService downloadSettings;

    private static final String VIEW_SELECT =
            "SELECT f.id, f.from_soft_id, f.from_version_id, f.orig_name, f.stored_name, f.file_size, " +
                    "f.sha256, f.add_time, s.skey AS soft_skey, COALESCE(s.download_auth, 0) AS soft_download_auth " +
                    "FROM ma_version_file f LEFT JOIN ma_soft s ON s.id = f.from_soft_id ";

    /**
     * 启动时自动建表 / 补列（幂等）。失败只记日志，不阻塞启动。
     */
    @PostConstruct
    public void initSchema() {
        try {
            jdbcTemplate.execute(
                    "CREATE TABLE IF NOT EXISTS ma_version_file (" +
                            "id INT NOT NULL AUTO_INCREMENT," +
                            "from_soft_id INT NOT NULL COMMENT '对应 ma_soft.id'," +
                            "from_version_id INT NOT NULL COMMENT '对应 ma_version.id'," +
                            "orig_name VARCHAR(255) NOT NULL COMMENT '用户上传时的原始文件名'," +
                            "stored_name VARCHAR(160) NOT NULL COMMENT '磁盘文件名（直链路径）'," +
                            "file_size BIGINT NOT NULL DEFAULT 0 COMMENT '文件大小(字节)'," +
                            "sha256 VARCHAR(64) NULL COMMENT '文件SHA-256'," +
                            "add_time INT NOT NULL COMMENT '上传时间(秒)'," +
                            "PRIMARY KEY (id)," +
                            "UNIQUE KEY uk_version (from_version_id)," +
                            "UNIQUE KEY uk_stored_name (stored_name)," +
                            "KEY idx_soft (from_soft_id)" +
                            ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='版本安装包'");
        } catch (Exception e) {
            log.warn("自动建表 ma_version_file 失败（可能数据库账号无 DDL 权限），" +
                    "请手动执行 resources/db/version_file_migration.sql: {}", e.getMessage());
        }
        try {
            jdbcTemplate.execute(
                    "CREATE TABLE IF NOT EXISTS ma_version_download_log (" +
                            "id INT NOT NULL AUTO_INCREMENT," +
                            "from_soft_id INT NOT NULL COMMENT '对应 ma_soft.id'," +
                            "from_version_id INT NOT NULL COMMENT '对应 ma_version.id'," +
                            "stored_name VARCHAR(160) NOT NULL COMMENT '下载的文件名'," +
                            "user_account VARCHAR(255) NULL COMMENT '登录下载的账号（公开下载为空）'," +
                            "ip VARCHAR(64) NULL COMMENT '下载者IP'," +
                            "add_time INT NOT NULL COMMENT '下载时间(秒)'," +
                            "PRIMARY KEY (id)," +
                            "KEY idx_version_time (from_version_id, add_time)," +
                            "KEY idx_soft_time (from_soft_id, add_time)" +
                            ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='版本安装包下载日志'");
        } catch (Exception e) {
            log.warn("自动建表 ma_version_download_log 失败（可能数据库账号无 DDL 权限），" +
                    "请手动执行 resources/db/version_file_migration.sql: {}", e.getMessage());
        }
        ensureDownloadAuthColumn();
        ensureConfigColumns();
        log.info("版本安装包存储目录: {}，下载接口前缀: {}，下载页地址前缀: {}（均可在后台「系统设置 → 下载设置」修改）",
                getBaseDir(), downloadSettings.getUrlPrefix(), downloadSettings.getPageBase());
    }

    /**
     * ma_soft 增加 download_auth 列：0=公开下载，1=需终端用户登录下载。
     * MySQL 不支持 ADD COLUMN IF NOT EXISTS，先查 information_schema 再 ALTER。
     */
    private void ensureDownloadAuthColumn() {
        try {
            Integer cnt = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM information_schema.COLUMNS " +
                            "WHERE TABLE_SCHEMA = DATABASE() AND LOWER(TABLE_NAME) = 'ma_soft' " +
                            "AND LOWER(COLUMN_NAME) = 'download_auth'", Integer.class);
            if (cnt == null || cnt == 0) {
                jdbcTemplate.execute("ALTER TABLE ma_soft ADD COLUMN download_auth TINYINT NOT NULL DEFAULT 0 " +
                        "COMMENT '下载验证：0=公开下载，1=需终端用户登录'");
                log.info("已为 ma_soft 增加 download_auth 列");
            }
        } catch (Exception e) {
            log.warn("检查/新增 ma_soft.download_auth 列失败（可能数据库账号无 DDL 权限），" +
                    "请手动执行 resources/db/version_file_migration.sql: {}", e.getMessage());
        }
    }

    /**
     * ma_config 补充下载设置列（非密钥配置，后台「系统设置」维护）。
     * MySQL 不支持 ADD COLUMN IF NOT EXISTS，逐列查 information_schema 后 ALTER。
     */
    private void ensureConfigColumns() {
        addColumnIfMissing("ma_config", "dl_dir",
                "VARCHAR(255) NOT NULL DEFAULT './files' COMMENT '安装包本地存储目录'");
        addColumnIfMissing("ma_config", "dl_url_prefix",
                "VARCHAR(255) NOT NULL DEFAULT '/myauth/dl/file/' COMMENT '安装包下载接口前缀'");
        addColumnIfMissing("ma_config", "dl_page_base",
                "VARCHAR(255) NOT NULL DEFAULT '/' COMMENT '公开下载页站点根地址前缀'");
        addColumnIfMissing("ma_config", "dl_ticket_ttl",
                "INT NOT NULL DEFAULT 3600 COMMENT '登录下载票据有效期(秒)'");
    }

    private void addColumnIfMissing(String table, String column, String ddl) {
        try {
            Integer cnt = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM information_schema.COLUMNS " +
                            "WHERE TABLE_SCHEMA = DATABASE() AND LOWER(TABLE_NAME) = ? " +
                            "AND LOWER(COLUMN_NAME) = ?", Integer.class, table, column);
            if (cnt == null || cnt == 0) {
                jdbcTemplate.execute("ALTER TABLE " + table + " ADD COLUMN " + column + " " + ddl);
                log.info("已为 {} 增加 {} 列", table, column);
            }
        } catch (Exception e) {
            log.warn("检查/新增 {}.{} 列失败（可能数据库账号无 DDL 权限），" +
                    "请手动执行 resources/db/version_file_migration.sql: {}", table, column, e.getMessage());
        }
    }

    /**
     * 上传/替换某版本的安装包。一个版本只保留一个文件，旧文件在数据库更新成功后删除。
     *
     * @return 文件视图（fileName/fileSize/sha256/downloadUrl/needLogin/统计等）
     */
    public Map<String, Object> upload(int softId, int versionId, String ver, MultipartFile file) throws IOException {
        String origName = cleanOrigName(file.getOriginalFilename());
        String ext = extractExt(origName);
        Path dir = getBaseDir();
        Files.createDirectories(dir);
        String storedName = buildStoredName(dir, ver, ext);
        Path tmp = safeResolve(storedName + ".tmp");
        Path target = safeResolve(storedName);

        String sha256;
        try (InputStream in = file.getInputStream();
             OutputStream out = Files.newOutputStream(tmp, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING)) {
            MessageDigest md = sha256Digest();
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) != -1) {
                md.update(buf, 0, n);
                out.write(buf, 0, n);
            }
            sha256 = toHex(md.digest());
        } catch (IOException | RuntimeException e) {
            deleteQuietly(tmp);
            throw e;
        }

        try {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            deleteQuietly(tmp);
            throw e;
        }

        long size = Files.size(target);
        int now = (int) (System.currentTimeMillis() / 1000);
        Map<String, Object> old = findRowByVersionId(versionId);
        try {
            // 单条 UPSERT 保证原子性：失败时旧记录仍在，不会出现「记录被删、旧文件成孤儿」
            jdbcTemplate.update(
                    "INSERT INTO ma_version_file " +
                            "(from_soft_id, from_version_id, orig_name, stored_name, file_size, sha256, add_time) " +
                            "VALUES (?, ?, ?, ?, ?, ?, ?) " +
                            "ON DUPLICATE KEY UPDATE from_soft_id = VALUES(from_soft_id), orig_name = VALUES(orig_name), " +
                            "stored_name = VALUES(stored_name), file_size = VALUES(file_size), " +
                            "sha256 = VALUES(sha256), add_time = VALUES(add_time)",
                    softId, versionId, origName, storedName, size, sha256, now);
        } catch (RuntimeException e) {
            // 数据库写入失败则回滚磁盘文件，避免出现无引用的孤儿文件
            deleteQuietly(target);
            throw e;
        }
        if (old != null) {
            deletePhysical(str(old.get("stored_name")));
        }
        log.info("版本安装包已上传: softId={}, versionId={}, origName={}, storedName={}, size={}",
                softId, versionId, origName, storedName, size);
        return getViewByVersionId(versionId);
    }

    /** 查询某版本的文件原始行（不含联表），不存在返回 null */
    private Map<String, Object> findRowByVersionId(int versionId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT id, from_soft_id, from_version_id, orig_name, stored_name, file_size, sha256, add_time " +
                        "FROM ma_version_file WHERE from_version_id = ?", versionId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    /** 查询某版本的文件视图（对外字段） */
    public Map<String, Object> getViewByVersionId(int versionId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(VIEW_SELECT + "WHERE f.from_version_id = ?", versionId);
        if (rows.isEmpty()) {
            return null;
        }
        Map<Integer, Map<String, Object>> stats = loadStats(Collections.singletonList(versionId));
        return toView(rows.get(0), stats.get(versionId));
    }

    /** 批量查询文件视图，key 为 versionId，供版本列表避免 N+1 查询 */
    public Map<Integer, Map<String, Object>> findViewsByVersionIds(Collection<Integer> versionIds) {
        Map<Integer, Map<String, Object>> result = new HashMap<>();
        if (versionIds == null || versionIds.isEmpty()) {
            return result;
        }
        List<Integer> ids = new ArrayList<>(versionIds);
        String placeholders = String.join(",", Collections.nCopies(ids.size(), "?"));
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                VIEW_SELECT + "WHERE f.from_version_id IN (" + placeholders + ")", ids.toArray());
        Map<Integer, Map<String, Object>> stats = loadStats(ids);
        for (Map<String, Object> row : rows) {
            int versionId = ((Number) row.get("from_version_id")).intValue();
            result.put(versionId, toView(row, stats.get(versionId)));
        }
        return result;
    }

    /**
     * 按磁盘文件名查询下载所需的完整信息（文件 + 版本 + 软件策略）。
     */
    public Map<String, Object> findDownloadRow(String storedName) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT f.id, f.from_soft_id, f.from_version_id, f.orig_name, f.stored_name, f.file_size, f.sha256, " +
                        "v.ver, v.status AS version_status, s.skey, s.name AS soft_name, s.status AS soft_status, " +
                        "COALESCE(s.download_auth, 0) AS soft_download_auth " +
                        "FROM ma_version_file f " +
                        "JOIN ma_version v ON v.id = f.from_version_id " +
                        "JOIN ma_soft s ON s.id = f.from_soft_id " +
                        "WHERE f.stored_name = ?", storedName);
        return rows.isEmpty() ? null : rows.get(0);
    }

    /** 按版本查询下载信息（用于 SDK 获取下载链接），ver 为空时取有安装包的最新启用版本 */
    public Map<String, Object> findDownloadRowByVersion(int softId, String ver) {
        String sql = "SELECT f.id, f.from_soft_id, f.from_version_id, f.orig_name, f.stored_name, f.file_size, f.sha256, " +
                "v.ver, v.status AS version_status, s.skey, s.name AS soft_name, s.status AS soft_status, " +
                "COALESCE(s.download_auth, 0) AS soft_download_auth " +
                "FROM ma_version_file f " +
                "JOIN ma_version v ON v.id = f.from_version_id " +
                "JOIN ma_soft s ON s.id = f.from_soft_id " +
                "WHERE f.from_soft_id = ? AND v.status = 1 " +
                (ver != null && !ver.isEmpty() ? "AND v.ver = ? " : "") +
                "ORDER BY v.ver DESC, v.id DESC LIMIT 1";
        Object[] args = (ver != null && !ver.isEmpty()) ? new Object[]{softId, ver} : new Object[]{softId};
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql, args);
        return rows.isEmpty() ? null : rows.get(0);
    }

    /**
     * 公开下载页软件与版本列表：只返回状态正常的软件、状态正常的版本且已上传安装包的条目。
     */
    public List<Map<String, Object>> listPublicPackages(String skey) {
        String sql = "SELECT s.id AS soft_id, s.skey, s.name AS soft_name, COALESCE(s.download_auth, 0) AS soft_download_auth, " +
                "v.id AS version_id, v.ver, v.upd_log, v.upd_time, f.orig_name, f.stored_name, f.file_size, f.add_time " +
                "FROM ma_version_file f " +
                "JOIN ma_version v ON v.id = f.from_version_id " +
                "JOIN ma_soft s ON s.id = f.from_soft_id " +
                "WHERE s.status = 1 AND v.status = 1 " +
                (skey != null && !skey.isEmpty() ? "AND s.skey = ? " : "") +
                "ORDER BY s.id ASC, v.upd_time DESC, v.id DESC";
        Object[] args = (skey != null && !skey.isEmpty()) ? new Object[]{skey} : new Object[]{};
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql, args);
        List<Integer> versionIds = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            versionIds.add(((Number) row.get("version_id")).intValue());
        }
        Map<Integer, Map<String, Object>> stats = loadStats(versionIds);

        Map<Integer, Map<String, Object>> softMap = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            int softId = ((Number) row.get("soft_id")).intValue();
            int versionId = ((Number) row.get("version_id")).intValue();
            boolean needLogin = ((Number) row.get("soft_download_auth")).intValue() == 1;
            Map<String, Object> soft = softMap.get(softId);
            if (soft == null) {
                soft = new LinkedHashMap<>();
                soft.put("skey", str(row.get("skey")));
                soft.put("name", str(row.get("soft_name")));
                soft.put("needLogin", needLogin);
                soft.put("versions", new ArrayList<Map<String, Object>>());
                softMap.put(softId, soft);
            }
            Map<String, Object> version = new LinkedHashMap<>();
            version.put("ver", str(row.get("ver")));
            version.put("updLog", str(row.get("upd_log")));
            version.put("updTime", row.get("upd_time"));
            version.put("fileName", str(row.get("orig_name")));
            version.put("fileSize", ((Number) row.get("file_size")).longValue());
            version.put("downloadUrl", buildUrl(str(row.get("stored_name"))));
            version.put("needLogin", needLogin);
            Map<String, Object> stat = stats.get(versionId);
            version.put("downloadCount", stat == null ? 0L : stat.get("downloadCount"));
            version.put("uniqueIpCount", stat == null ? 0L : stat.get("uniqueIpCount"));
            version.put("lastDownloadTime", stat == null ? null : stat.get("lastDownloadTime"));
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> versions = (List<Map<String, Object>>) soft.get("versions");
            versions.add(version);
        }
        return new ArrayList<>(softMap.values());
    }

    /** 记录一次下载（在请求开始传输且从 0 字节开始时调用），统计以此明细表为唯一数据源 */
    public void recordDownload(int softId, int versionId, String storedName, String userAccount, String ip) {
        try {
            jdbcTemplate.update(
                    "INSERT INTO ma_version_download_log " +
                            "(from_soft_id, from_version_id, stored_name, user_account, ip, add_time) " +
                            "VALUES (?, ?, ?, ?, ?, ?)",
                    softId, versionId, storedName,
                    userAccount == null ? "" : substring(userAccount, 255),
                    ip == null ? "" : substring(ip, 64),
                    (int) (System.currentTimeMillis() / 1000));
        } catch (Exception e) {
            // 统计失败不影响下载本身
            log.warn("记录下载日志失败: versionId={}, msg={}", versionId, e.getMessage());
        }
    }

    private Map<Integer, Map<String, Object>> loadStats(Collection<Integer> versionIds) {
        Map<Integer, Map<String, Object>> result = new HashMap<>();
        if (versionIds == null || versionIds.isEmpty()) {
            return result;
        }
        List<Integer> ids = new ArrayList<>(versionIds);
        String placeholders = String.join(",", Collections.nCopies(ids.size(), "?"));
        try {
            List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                    "SELECT from_version_id, COUNT(*) AS cnt, COUNT(DISTINCT ip) AS ip_cnt, MAX(add_time) AS last_time " +
                            "FROM ma_version_download_log WHERE from_version_id IN (" + placeholders + ") " +
                            "GROUP BY from_version_id", ids.toArray());
            for (Map<String, Object> row : rows) {
                int versionId = ((Number) row.get("from_version_id")).intValue();
                Map<String, Object> stat = new HashMap<>();
                stat.put("downloadCount", ((Number) row.get("cnt")).longValue());
                stat.put("uniqueIpCount", ((Number) row.get("ip_cnt")).longValue());
                Object last = row.get("last_time");
                stat.put("lastDownloadTime", last == null ? null : ((Number) last).intValue());
                result.put(versionId, stat);
            }
        } catch (Exception e) {
            log.warn("查询下载统计失败: {}", e.getMessage());
        }
        return result;
    }

    /** 删除某版本的安装包（记录 + 磁盘文件 + 下载日志） */
    public void deleteByVersionId(int versionId) {
        Map<String, Object> row = findRowByVersionId(versionId);
        if (row == null) {
            return;
        }
        jdbcTemplate.update("DELETE FROM ma_version_file WHERE from_version_id = ?", versionId);
        jdbcTemplate.update("DELETE FROM ma_version_download_log WHERE from_version_id = ?", versionId);
        deletePhysical(str(row.get("stored_name")));
        log.info("版本安装包已删除: versionId={}", versionId);
    }

    /** 删除某软件下所有安装包（记录 + 磁盘文件 + 下载日志），删除软件时调用 */
    public void deleteBySoftId(int softId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT stored_name FROM ma_version_file WHERE from_soft_id = ?", softId);
        jdbcTemplate.update("DELETE FROM ma_version_file WHERE from_soft_id = ?", softId);
        jdbcTemplate.update("DELETE FROM ma_version_download_log WHERE from_soft_id = ?", softId);
        for (Map<String, Object> row : rows) {
            deletePhysical(str(row.get("stored_name")));
        }
    }

    private Map<String, Object> toView(Map<String, Object> row, Map<String, Object> stat) {
        if (row == null) {
            return null;
        }
        String storedName = str(row.get("stored_name"));
        boolean needLogin = row.get("soft_download_auth") != null
                && ((Number) row.get("soft_download_auth")).intValue() == 1;
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("versionId", ((Number) row.get("from_version_id")).intValue());
        view.put("fileName", str(row.get("orig_name")));
        view.put("fileSize", ((Number) row.get("file_size")).longValue());
        view.put("sha256", str(row.get("sha256")));
        view.put("downloadUrl", buildUrl(storedName));
        view.put("needLogin", needLogin);
        view.put("downloadPageUrl", buildPageUrl(str(row.get("soft_skey"))));
        view.put("addTime", row.get("add_time"));
        view.put("downloadCount", stat == null ? 0L : stat.get("downloadCount"));
        view.put("uniqueIpCount", stat == null ? 0L : stat.get("uniqueIpCount"));
        view.put("lastDownloadTime", stat == null ? null : stat.get("lastDownloadTime"));
        return view;
    }

    /** 文件下载接口地址（不带票据） */
    public String buildUrl(String storedName) {
        String prefix = downloadSettings.getUrlPrefix();
        if (!prefix.endsWith("/")) {
            prefix = prefix + "/";
        }
        return prefix + storedName;
    }

    /** 公开下载页地址（hash 路由），skey 用于预选软件 */
    public String buildPageUrl(String skey) {
        String base = downloadSettings.getPageBase();
        if (!base.endsWith("/")) {
            base = base + "/";
        }
        return base + "#/Soft/download?skey=" + (skey == null ? "" : skey);
    }

    /** 把磁盘文件名解析为实际路径，并校验不能越出存储目录 */
    public Path resolveStoredPath(String storedName) {
        return safeResolve(storedName);
    }

    private Path getBaseDir() {
        return Paths.get(downloadSettings.getStorageDir()).toAbsolutePath().normalize();
    }

    private Path safeResolve(String name) {
        Path dir = getBaseDir();
        Path p = dir.resolve(name).normalize();
        if (!p.startsWith(dir)) {
            throw new IllegalArgumentException("非法文件路径");
        }
        return p;
    }

    private String buildStoredName(Path dir, String ver, String ext) {
        String safeVer = ver == null ? "" : ver.trim().replaceAll("[^A-Za-z0-9._-]", "_").replaceAll("_+", "_");
        if (safeVer.length() > 40) {
            safeVer = safeVer.substring(0, 40);
        }
        if (safeVer.isEmpty()) {
            safeVer = "ver";
        }
        for (int i = 0; i < 5; i++) {
            String rand = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
            String name = safeVer + "-" + rand + (ext.isEmpty() ? "" : "." + ext);
            if (!Files.exists(dir.resolve(name))) {
                return name;
            }
        }
        // 极小概率连续重名，退化为完整 UUID
        return safeVer + "-" + UUID.randomUUID().toString().replace("-", "") + (ext.isEmpty() ? "" : "." + ext);
    }

    private void deletePhysical(String storedName) {
        if (storedName == null || storedName.isEmpty()) {
            return;
        }
        try {
            deleteQuietly(safeResolve(storedName));
        } catch (Exception e) {
            log.warn("删除安装包文件失败: storedName={}, msg={}", storedName, e.getMessage());
        }
    }

    private void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException e) {
            log.warn("删除文件失败: {}, msg={}", path, e.getMessage());
        }
    }

    private static String cleanOrigName(String name) {
        if (name == null || name.trim().isEmpty()) {
            return "file";
        }
        String n = name.replace('\\', '/');
        int idx = n.lastIndexOf('/');
        if (idx >= 0) {
            n = n.substring(idx + 1);
        }
        n = n.replaceAll("[\\r\\n\\t]", "_").trim();
        if (n.isEmpty()) {
            n = "file";
        }
        if (n.length() > 255) {
            n = n.substring(n.length() - 255);
        }
        return n;
    }

    private static String extractExt(String origName) {
        int idx = origName.lastIndexOf('.');
        if (idx <= 0 || idx >= origName.length() - 1) {
            return "";
        }
        String ext = origName.substring(idx + 1).toLowerCase();
        return ext.matches("[a-z0-9]{1,10}") ? ext : "";
    }

    private static MessageDigest sha256Digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }

    private static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }

    private static String substring(String s, int maxLen) {
        return s.length() <= maxLen ? s : s.substring(0, maxLen);
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }
}

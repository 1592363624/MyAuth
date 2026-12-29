package cn.daenx.myauth.configbucket;

import cn.daenx.myauth.main.entity.Admin;
import com.alibaba.fastjson.JSON;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 配置桶业务：管理员建桶并分配成员，成员按权限查看/编辑内容，公开 Key 供软件读取。
 *
 * 权限：1=只读，2=可编辑内容，3=可管理成员与 Key；管理员在后台拥有全部权限。
 *
 * @author Shell
 */
@Slf4j
@Service
public class BucketService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String KEY_CHARS = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    private static final int MAX_CONTENT_LENGTH = 2 * 1024 * 1024;

    @Resource
    private JdbcTemplate jdbcTemplate;
    @Resource
    private BucketGuard guard;
    @Resource
    private BucketAuthService authService;

    // ------------------------------------------------------------------
    // 用户端：我的桶
    // ------------------------------------------------------------------

    /** 当前账号被分配的所有桶（同一桶同时以网站/软件账号分配时取最高权限） */
    public List<Map<String, Object>> listMyBuckets(BucketPrincipal principal) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT b.id, b.name, b.content_type, b.description, b.status, b.add_time, b.upd_time, m.permission, " +
                        "m.account_type AS my_account_type FROM ma_config_bucket_member m " +
                        "JOIN ma_config_bucket b ON b.id = m.bucket_id " +
                        "WHERE m.status = 1 AND b.status = 1 AND m.account_type = ? " +
                        "AND ((m.account_type IN ('site','admin') AND m.site_user_id = ?) " +
                        "OR (m.account_type = 'soft' AND m.from_soft_id = ? AND m.user_account = ?)) " +
                        "ORDER BY b.upd_time DESC, b.id DESC",
                principal.getAccountType(), principal.getSiteUserId(),
                principal.getFromSoftId(), principal.getUserAccount());
        Map<Integer, Map<String, Object>> merged = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            int id = toInt(row.get("id"), 0);
            Map<String, Object> existing = merged.get(id);
            if (existing == null) {
                merged.put(id, row);
            } else if (toInt(row.get("permission"), 0) > toInt(existing.get("permission"), 0)) {
                merged.put(id, row);
            }
        }
        return new ArrayList<>(merged.values());
    }

    /** 校验成员资格与权限，返回桶记录 */
    public Map<String, Object> requireBucket(BucketPrincipal principal, int bucketId, int minPermission) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT m.permission FROM ma_config_bucket_member m WHERE m.bucket_id = ? AND m.status = 1 " +
                        "AND m.account_type = ? AND ((m.account_type IN ('site','admin') AND m.site_user_id = ?) " +
                        "OR (m.account_type = 'soft' AND m.from_soft_id = ? AND m.user_account = ?))",
                bucketId, principal.getAccountType(), principal.getSiteUserId(),
                principal.getFromSoftId(), principal.getUserAccount());
        int permission = 0;
        for (Map<String, Object> row : rows) {
            permission = Math.max(permission, toInt(row.get("permission"), 0));
        }
        if (permission == 0) {
            throw BucketException.forbidden("你没有该配置桶的访问权限");
        }
        if (permission < minPermission) {
            throw BucketException.forbidden("你的权限不足，需要" + permissionName(minPermission));
        }
        List<Map<String, Object>> buckets = jdbcTemplate.queryForList(
                "SELECT id, name, content, content_type, description, status, created_by, add_time, upd_time " +
                        "FROM ma_config_bucket WHERE id = ?", bucketId);
        if (buckets.isEmpty()) {
            throw BucketException.notFound("配置桶不存在");
        }
        Map<String, Object> bucket = buckets.get(0);
        bucket.put("myPermission", permission);
        return bucket;
    }

    public Map<String, Object> getMyBucket(BucketPrincipal principal, int bucketId) {
        return requireBucket(principal, bucketId, 1);
    }

    public void saveContent(BucketPrincipal principal, int bucketId, String content, HttpServletRequest request) {
        Map<String, Object> bucket = requireBucket(principal, bucketId, 2);
        String validated = validateContent(content, str(bucket.get("content_type")));
        jdbcTemplate.update("UPDATE ma_config_bucket SET content = ?, upd_time = ? WHERE id = ?",
                validated, now(), bucketId);
        guard.log(bucketId, principal.getAccountType(), principal.accountKey(), "upd", request, "修改配置内容");
    }

    public List<Map<String, Object>> listMyBindings(BucketPrincipal principal) {
        if (!BucketPrincipal.TYPE_SITE.equals(principal.getAccountType())) {
            return new ArrayList<>();
        }
        return jdbcTemplate.queryForList(
                "SELECT b.id, b.from_soft_id, s.name AS soft_name, b.user_account, b.add_time " +
                        "FROM ma_site_user_bind b LEFT JOIN ma_soft s ON s.id = b.from_soft_id " +
                        "WHERE b.site_user_id = ? ORDER BY b.id DESC", principal.getSiteUserId());
    }

    /** 网站账号绑定软件账号（便于管理员直接按软件账号分配） */
    public Map<String, Object> bindSoftAccount(BucketPrincipal principal, String skey, String user,
                                               String pass, String ckey, HttpServletRequest request) {
        if (!BucketPrincipal.TYPE_SITE.equals(principal.getAccountType())) {
            throw BucketException.badRequest("仅网站账号需要绑定软件账号");
        }
        BucketAuthService.SoftAccount soft = authService.verifySoftAccount(skey, user, pass, ckey, request);
        Integer exists = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM ma_site_user_bind WHERE site_user_id = ? AND from_soft_id = ? AND user_account = ?",
                Integer.class, principal.getSiteUserId(), soft.softId(), soft.user());
        if (exists == null || exists == 0) {
            jdbcTemplate.update("INSERT INTO ma_site_user_bind (site_user_id, from_soft_id, user_account, add_time) " +
                            "VALUES (?, ?, ?, ?)",
                    principal.getSiteUserId(), soft.softId(), soft.user(), now());
        }
        guard.log(0, principal.getAccountType(), principal.accountKey(), "bind", request,
                "绑定软件账号：" + soft.skey() + "/" + soft.user());
        return Map.of("fromSoftId", soft.softId(), "user", soft.user());
    }

    // ------------------------------------------------------------------
    // 用户端：成员与 Key（需管理权限）
    // ------------------------------------------------------------------

    public List<Map<String, Object>> listMembers(BucketPrincipal principal, int bucketId) {
        requireBucket(principal, bucketId, 1);
        return listMembersRaw(bucketId);
    }

    public Map<String, Object> addMember(BucketPrincipal principal, int bucketId, String accountType,
                                         Integer siteUserId, Integer fromSoftId, String userAccount,
                                         Integer permission, HttpServletRequest request) {
        requireBucket(principal, bucketId, 3);
        if ("admin".equals(accountType) && !BucketPrincipal.TYPE_ADMIN.equals(principal.getAccountType())) {
            throw BucketException.forbidden("仅管理员账号可添加管理员成员");
        }
        Map<String, Object> result = addMemberRaw(bucketId, accountType, siteUserId, fromSoftId, userAccount, permission);
        guard.log(bucketId, principal.getAccountType(), principal.accountKey(), "member_add", request,
                "新增成员：" + accountType + "/" + ("soft".equals(accountType) ? userAccount : siteUserId));
        return result;
    }

    public void removeMember(BucketPrincipal principal, int bucketId, int memberId, HttpServletRequest request) {
        requireBucket(principal, bucketId, 3);
        jdbcTemplate.update("UPDATE ma_config_bucket_member SET status = 0 WHERE id = ? AND bucket_id = ?",
                memberId, bucketId);
        guard.log(bucketId, principal.getAccountType(), principal.accountKey(), "member_del", request,
                "移除成员 #" + memberId);
    }

    public List<Map<String, Object>> listKeys(BucketPrincipal principal, int bucketId) {
        requireBucket(principal, bucketId, 1);
        return listKeysRaw(bucketId);
    }

    public Map<String, Object> createKey(BucketPrincipal principal, int bucketId, String name,
                                         Long expireTime, Integer permission, HttpServletRequest request) {
        requireBucket(principal, bucketId, 3);
        boolean canWrite = permission != null && permission >= 2;
        Map<String, Object> result = createKeyRaw(bucketId, name, expireTime, canWrite, principal.displayName());
        guard.log(bucketId, principal.getAccountType(), principal.accountKey(), "key_create", request,
                "创建配置 Key：" + str(name) + (canWrite ? "（读写）" : "（只读）"));
        return result;
    }

    public void revokeKey(BucketPrincipal principal, int bucketId, int keyId, HttpServletRequest request) {
        requireBucket(principal, bucketId, 3);
        jdbcTemplate.update("UPDATE ma_config_bucket_key SET status = 0 WHERE id = ? AND bucket_id = ?", keyId, bucketId);
        guard.log(bucketId, principal.getAccountType(), principal.accountKey(), "key_revoke", request,
                "撤销配置 Key #" + keyId);
    }

    public List<Map<String, Object>> listLogs(BucketPrincipal principal, int bucketId) {
        requireBucket(principal, bucketId, 1);
        return listLogsRaw(bucketId);
    }

    /** 管理权限成员挑选协作者时使用的候选账号（需管理权限，避免普通用户遍历账号） */
    public Map<String, Object> candidateAccounts(BucketPrincipal principal, int bucketId, String type, String keyword, int limit) {
        requireBucket(principal, bucketId, 3);
        if ("admin".equals(type) && !BucketPrincipal.TYPE_ADMIN.equals(principal.getAccountType())) {
            throw BucketException.forbidden("仅管理员账号可查看管理员列表");
        }
        return listAccountsRaw(type, keyword, limit);
    }

    // ------------------------------------------------------------------
    // 公开读取
    // ------------------------------------------------------------------

    public Map<String, Object> readByKey(String key, HttpServletRequest request) {
        guard.checkPublicReadRate(request);
        if (key == null || key.trim().isEmpty()) {
            throw BucketException.badRequest("configKey不能为空");
        }
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT k.bucket_id, k.status, k.expire_time, k.can_write, b.status AS bucket_status, " +
                        "b.name, b.content_type, b.content, b.upd_time " +
                        "FROM ma_config_bucket_key k JOIN ma_config_bucket b ON b.id = k.bucket_id " +
                        "WHERE k.config_key = ?", key.trim());
        if (rows.isEmpty()) {
            guard.log(0, "public", "", "deny", request, "无效配置 Key");
            throw BucketException.unauthorized("配置 Key 无效");
        }
        Map<String, Object> row = rows.get(0);
        int bucketId = toInt(row.get("bucket_id"), 0);
        if (toInt(row.get("status"), 0) != 1) {
            guard.log(bucketId, "public", "", "deny", request, "配置 Key 已撤销");
            throw BucketException.forbidden("配置 Key 已撤销");
        }
        long expire = row.get("expire_time") == null ? -1L : ((Number) row.get("expire_time")).longValue();
        if (expire != -1 && expire < now()) {
            guard.log(bucketId, "public", "", "deny", request, "配置 Key 已过期");
            throw BucketException.forbidden("配置 Key 已过期");
        }
        if (toInt(row.get("bucket_status"), 0) != 1) {
            guard.log(bucketId, "public", "", "deny", request, "配置桶已停用");
            throw BucketException.forbidden("配置桶已停用");
        }
        String content = str(row.get("content"));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("bucketId", bucketId);
        result.put("name", str(row.get("name")));
        result.put("contentType", str(row.get("content_type")));
        result.put("content", content);
        result.put("canWrite", toInt(row.get("can_write"), 0) == 1);
        result.put("updateTime", toLong(row.get("upd_time"), 0L));
        if ("json".equalsIgnoreCase(str(row.get("content_type"))) && !content.trim().isEmpty()) {
            try {
                result.put("data", JSON.parse(content));
            } catch (Exception e) {
                log.warn("配置桶 JSON 解析失败: bucketId={}, msg={}", bucketId, e.getMessage());
            }
        }
        jdbcTemplate.update("UPDATE ma_config_bucket_key SET use_count = use_count + 1, last_use_time = ? WHERE config_key = ?",
                now(), key.trim());
        guard.log(bucketId, "public", "", "read", request, "公开 Key 读取");
        return result;
    }

    /** 公开 Key 写入：仅 can_write=1 的 Key 可用，校验 Key/桶状态与内容格式 */
    public Map<String, Object> writeByKey(String key, String content, HttpServletRequest request) {
        guard.checkPublicWriteRate(request);
        if (key == null || key.trim().isEmpty()) {
            throw BucketException.badRequest("configKey不能为空");
        }
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT k.id AS key_id, k.bucket_id, k.status, k.expire_time, k.can_write, " +
                        "b.status AS bucket_status, b.name, b.content_type " +
                        "FROM ma_config_bucket_key k JOIN ma_config_bucket b ON b.id = k.bucket_id " +
                        "WHERE k.config_key = ?", key.trim());
        if (rows.isEmpty()) {
            guard.log(0, "public", "", "deny", request, "无效配置 Key（写入）");
            throw BucketException.unauthorized("配置 Key 无效");
        }
        Map<String, Object> row = rows.get(0);
        int bucketId = toInt(row.get("bucket_id"), 0);
        int keyId = toInt(row.get("key_id"), 0);
        if (toInt(row.get("status"), 0) != 1) {
            guard.log(bucketId, "public", "key#" + keyId, "deny", request, "配置 Key 已撤销（写入）");
            throw BucketException.forbidden("配置 Key 已撤销");
        }
        long expire = row.get("expire_time") == null ? -1L : ((Number) row.get("expire_time")).longValue();
        if (expire != -1 && expire < now()) {
            guard.log(bucketId, "public", "key#" + keyId, "deny", request, "配置 Key 已过期（写入）");
            throw BucketException.forbidden("配置 Key 已过期");
        }
        if (toInt(row.get("bucket_status"), 0) != 1) {
            guard.log(bucketId, "public", "key#" + keyId, "deny", request, "配置桶已停用（写入）");
            throw BucketException.forbidden("配置桶已停用");
        }
        if (toInt(row.get("can_write"), 0) != 1) {
            guard.log(bucketId, "public", "key#" + keyId, "deny", request, "只读 Key 尝试写入");
            throw BucketException.forbidden("该配置 Key 为只读，不能修改内容");
        }
        String contentType = str(row.get("content_type"));
        String validated = validateContent(content, contentType);
        int now = now();
        jdbcTemplate.update("UPDATE ma_config_bucket SET content = ?, upd_time = ? WHERE id = ?",
                validated, now, bucketId);
        jdbcTemplate.update("UPDATE ma_config_bucket_key SET use_count = use_count + 1, last_use_time = ? WHERE config_key = ?",
                now, key.trim());
        guard.log(bucketId, "public", "key#" + keyId, "upd", request, "公开 Key 修改内容");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("bucketId", bucketId);
        result.put("name", str(row.get("name")));
        result.put("contentType", contentType);
        result.put("content", validated);
        result.put("updateTime", now);
        if ("json".equalsIgnoreCase(contentType) && !validated.trim().isEmpty()) {
            result.put("data", JSON.parse(validated));
        }
        return result;
    }

    // ------------------------------------------------------------------
    // 管理员：桶
    // ------------------------------------------------------------------

    /** 是否超级管理员角色（ma_role.from_soft_id = 0），超级管理员可管理全部桶 */
    public boolean isSuperAdmin(Admin admin) {
        if (admin == null || admin.getRole() == null) {
            return false;
        }
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT from_soft_id FROM ma_role WHERE id = ?", admin.getRole());
        return !rows.isEmpty() && "0".equals(str(rows.get(0).get("from_soft_id")).trim());
    }

    /** 把后台管理员包装为配置桶成员身份（account_type=admin，site_user_id=ma_admin.id） */
    public BucketPrincipal adminPrincipal(Admin admin) {
        BucketPrincipal principal = new BucketPrincipal();
        principal.setAccountType(BucketPrincipal.TYPE_ADMIN);
        principal.setSiteUserId(admin == null || admin.getId() == null ? 0 : admin.getId());
        principal.setUsername(admin == null ? "" : str(admin.getUser()));
        return principal;
    }

    /**
     * 后台配置桶列表：
     * 超级管理员可见全部桶；普通管理员只可见分配给自己的桶（按成员权限控制可编辑/可管理）。
     */
    public Map<String, Object> adminListBuckets(Admin admin, String name, Integer status, int pageIndex, int pageSize) {
        boolean superAdmin = isSuperAdmin(admin);
        String from;
        String selectExtra;
        List<Object> args = new ArrayList<>();
        if (superAdmin) {
            from = " FROM ma_config_bucket b";
            selectExtra = ", 3 AS my_permission";
        } else {
            from = " FROM ma_config_bucket b JOIN ma_config_bucket_member m ON m.bucket_id = b.id " +
                    "AND m.account_type = 'admin' AND m.site_user_id = ? AND m.status = 1";
            args.add(admin == null || admin.getId() == null ? 0 : admin.getId());
            selectExtra = ", m.permission AS my_permission";
        }
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        if (name != null && !name.trim().isEmpty()) {
            where.append(" AND b.name LIKE ?");
            args.add("%" + name.trim() + "%");
        }
        if (status != null) {
            where.append(" AND b.status = ?");
            args.add(status);
        }
        Long total = jdbcTemplate.queryForObject("SELECT COUNT(DISTINCT b.id)" + from + where,
                Long.class, args.toArray());
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(pageSize);
        pageArgs.add(Math.max(0, pageIndex - 1) * pageSize);
        List<Map<String, Object>> records = jdbcTemplate.queryForList(
                "SELECT b.id, b.name, b.content_type, b.description, b.status, b.created_by, b.add_time, b.upd_time, " +
                        "CHAR_LENGTH(b.content) AS content_length" + selectExtra + from + where +
                        " ORDER BY b.upd_time DESC, b.id DESC LIMIT ? OFFSET ?", pageArgs.toArray());
        Map<String, Object> result = new HashMap<>();
        result.put("records", records);
        result.put("total", total == null ? 0 : total);
        result.put("superAdmin", superAdmin);
        return result;
    }

    /** 后台查看桶详情：超级管理员返回全部，普通管理员按成员权限校验并返回 myPermission */
    public Map<String, Object> adminViewBucket(Admin admin, int id) {
        if (isSuperAdmin(admin)) {
            Map<String, Object> bucket = adminGetBucket(id);
            bucket.put("myPermission", 3);
            return bucket;
        }
        return requireBucket(adminPrincipal(admin), id, 1);
    }

    public Map<String, Object> adminGetBucket(int id) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT id, name, content, content_type, description, status, created_by, add_time, upd_time " +
                        "FROM ma_config_bucket WHERE id = ?", id);
        if (rows.isEmpty()) {
            throw BucketException.notFound("配置桶不存在");
        }
        return rows.get(0);
    }

    public Map<String, Object> adminCreateBucket(String name, String contentType, String description,
                                                 String content, String adminAccount, HttpServletRequest request) {
        String n = requireName(name);
        String type = normalizeContentType(contentType);
        String c = validateContent(content, type);
        jdbcTemplate.update("INSERT INTO ma_config_bucket (name, content, content_type, description, status, created_by, add_time, upd_time) " +
                        "VALUES (?, ?, ?, ?, 1, ?, ?, ?)", n, c, type, str(description), str(adminAccount), now(), now());
        int id = lastInsertId();
        guard.log(id, "admin", str(adminAccount), "create", request, "创建配置桶：" + n);
        return Map.of("id", id, "name", n);
    }

    public void adminUpdateBucket(int id, String name, String contentType, String description,
                                  String content, Integer status, String adminAccount, HttpServletRequest request) {
        adminGetBucket(id);
        StringBuilder sql = new StringBuilder("UPDATE ma_config_bucket SET upd_time = ?");
        List<Object> args = new ArrayList<>();
        args.add(now());
        if (name != null) {
            sql.append(", name = ?");
            args.add(requireName(name));
        }
        if (contentType != null) {
            sql.append(", content_type = ?");
            args.add(normalizeContentType(contentType));
        }
        if (description != null) {
            sql.append(", description = ?");
            args.add(str(description));
        }
        if (content != null) {
            String type = contentType == null ? str(adminGetBucket(id).get("content_type")) : normalizeContentType(contentType);
            sql.append(", content = ?");
            args.add(validateContent(content, type));
        }
        if (status != null) {
            sql.append(", status = ?");
            args.add(status == 1 ? 1 : 0);
        }
        sql.append(" WHERE id = ?");
        args.add(id);
        jdbcTemplate.update(sql.toString(), args.toArray());
        guard.log(id, "admin", str(adminAccount), "upd", request, "修改配置桶 #" + id);
    }

    public void adminDeleteBucket(int id, String adminAccount, HttpServletRequest request) {
        adminGetBucket(id);
        jdbcTemplate.update("DELETE FROM ma_config_bucket_member WHERE bucket_id = ?", id);
        jdbcTemplate.update("DELETE FROM ma_config_bucket_key WHERE bucket_id = ?", id);
        jdbcTemplate.update("DELETE FROM ma_config_bucket WHERE id = ?", id);
        guard.log(id, "admin", str(adminAccount), "del", request, "删除配置桶 #" + id);
    }

    /** 供后台分配成员时选择账号：site=网站账号，admin=管理员账号，soft=软件账号 */
    public Map<String, Object> adminListAccounts(String type, String keyword, int limit) {
        return listAccountsRaw(type, keyword, limit);
    }

    private Map<String, Object> listAccountsRaw(String type, String keyword, int limit) {
        String kw = keyword == null ? "" : keyword.trim();
        int size = Math.max(1, Math.min(200, limit <= 0 ? 50 : limit));
        if ("soft".equals(type)) {
            // 注意：ma_user 没有 status 列（软件账号是否可用由授权到期时间 auth_time 控制），不要查 u.status
            List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                    "SELECT u.from_soft_id, s.name AS soft_name, u.user " +
                            "FROM ma_user u LEFT JOIN ma_soft s ON s.id = u.from_soft_id " +
                            "WHERE u.user LIKE ? ORDER BY u.id DESC LIMIT " + size, "%" + kw + "%");
            return Map.of("records", rows);
        }
        if ("admin".equals(type)) {
            List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                    "SELECT id AS site_user_id, user, qq, status FROM ma_admin " +
                            "WHERE user LIKE ? ORDER BY id DESC LIMIT " + size, "%" + kw + "%");
            return Map.of("records", rows);
        }
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT id AS site_user_id, username, nickname, status FROM ma_site_user " +
                        "WHERE username LIKE ? OR nickname LIKE ? ORDER BY id DESC LIMIT " + size,
                "%" + kw + "%", "%" + kw + "%");
        return Map.of("records", rows);
    }

    // ------------------------------------------------------------------
    // 管理员：成员 / Key / 日志（复用内部实现，权限恒定为管理员）
    // ------------------------------------------------------------------

    public List<Map<String, Object>> adminListMembers(int bucketId) {
        return listMembersRaw(bucketId);
    }

    public Map<String, Object> adminAddMember(int bucketId, String accountType, Integer siteUserId,
                                              Integer fromSoftId, String userAccount, Integer permission,
                                              String adminAccount, HttpServletRequest request) {
        Map<String, Object> result = addMemberRaw(bucketId, accountType, siteUserId, fromSoftId, userAccount, permission);
        guard.log(bucketId, "admin", str(adminAccount), "member_add", request,
                "管理员新增成员：" + accountType + "/" + ("soft".equals(accountType) ? userAccount : siteUserId));
        return result;
    }

    public void adminRemoveMember(int bucketId, int memberId, String adminAccount, HttpServletRequest request) {
        jdbcTemplate.update("UPDATE ma_config_bucket_member SET status = 0 WHERE id = ? AND bucket_id = ?", memberId, bucketId);
        guard.log(bucketId, "admin", str(adminAccount), "member_del", request, "管理员移除成员 #" + memberId);
    }

    public List<Map<String, Object>> adminListKeys(int bucketId) {
        return listKeysRaw(bucketId);
    }

    public Map<String, Object> adminCreateKey(int bucketId, String name, Long expireTime, Integer permission,
                                              String adminAccount, HttpServletRequest request) {
        boolean canWrite = permission != null && permission >= 2;
        Map<String, Object> result = createKeyRaw(bucketId, name, expireTime, canWrite, str(adminAccount));
        guard.log(bucketId, "admin", str(adminAccount), "key_create", request,
                "管理员创建配置 Key" + (canWrite ? "（读写）" : "（只读）"));
        return result;
    }

    public void adminRevokeKey(int bucketId, int keyId, String adminAccount, HttpServletRequest request) {
        jdbcTemplate.update("UPDATE ma_config_bucket_key SET status = 0 WHERE id = ? AND bucket_id = ?", keyId, bucketId);
        guard.log(bucketId, "admin", str(adminAccount), "key_revoke", request, "管理员撤销配置 Key #" + keyId);
    }

    public List<Map<String, Object>> adminListLogs(int bucketId) {
        return listLogsRaw(bucketId);
    }

    // ------------------------------------------------------------------
    // 内部实现
    // ------------------------------------------------------------------

    private List<Map<String, Object>> listMembersRaw(int bucketId) {
        return jdbcTemplate.queryForList(
                "SELECT m.id, m.account_type, m.site_user_id, m.from_soft_id, m.user_account, m.permission, m.status, m.add_time, " +
                        "u.username AS site_username, u.nickname AS site_nickname, s.name AS soft_name, a.user AS admin_user " +
                        "FROM ma_config_bucket_member m " +
                        "LEFT JOIN ma_site_user u ON u.id = m.site_user_id AND m.account_type = 'site' " +
                        "LEFT JOIN ma_soft s ON s.id = m.from_soft_id AND m.account_type = 'soft' " +
                        "LEFT JOIN ma_admin a ON a.id = m.site_user_id AND m.account_type = 'admin' " +
                        "WHERE m.bucket_id = ? ORDER BY m.status DESC, m.id DESC", bucketId);
    }

    private Map<String, Object> addMemberRaw(int bucketId, String accountType, Integer siteUserId,
                                             Integer fromSoftId, String userAccount, Integer permission) {
        adminGetBucket(bucketId);
        String type = "soft".equals(accountType) ? "soft" : ("admin".equals(accountType) ? "admin" : "site");
        int perm = permission == null ? 1 : permission;
        if (perm < 1 || perm > 3) {
            throw BucketException.badRequest("权限只能是 1(只读)/2(可编辑)/3(可管理)");
        }
        int siteId = 0;
        int softId = 0;
        String account = "";
        if ("site".equals(type)) {
            siteId = siteUserId == null ? 0 : siteUserId;
            if (siteId <= 0) {
                throw BucketException.badRequest("请选择网站账号");
            }
            Integer cnt = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM ma_site_user WHERE id = ?", Integer.class, siteId);
            if (cnt == null || cnt == 0) {
                throw BucketException.notFound("网站账号不存在");
            }
        } else if ("admin".equals(type)) {
            siteId = siteUserId == null ? 0 : siteUserId;
            if (siteId <= 0) {
                throw BucketException.badRequest("请选择管理员账号");
            }
            Integer cnt = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM ma_admin WHERE id = ?", Integer.class, siteId);
            if (cnt == null || cnt == 0) {
                throw BucketException.notFound("管理员账号不存在");
            }
        } else {
            softId = fromSoftId == null ? 0 : fromSoftId;
            account = userAccount == null ? "" : userAccount.trim();
            if (softId <= 0 || account.isEmpty()) {
                throw BucketException.badRequest("请选择软件并填写软件账号");
            }
            Integer cnt = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM ma_user WHERE from_soft_id = ? AND user = ?", Integer.class, softId, account);
            if (cnt == null || cnt == 0) {
                throw BucketException.notFound("软件账号不存在");
            }
        }
        List<Map<String, Object>> existing = jdbcTemplate.queryForList(
                "SELECT id, status FROM ma_config_bucket_member WHERE bucket_id = ? AND account_type = ? " +
                        "AND site_user_id = ? AND from_soft_id = ? AND user_account = ?",
                bucketId, type, siteId, softId, account);
        if (!existing.isEmpty()) {
            int id = toInt(existing.get(0).get("id"), 0);
            jdbcTemplate.update("UPDATE ma_config_bucket_member SET permission = ?, status = 1 WHERE id = ?", perm, id);
            return Map.of("id", id, "updated", true);
        }
        jdbcTemplate.update("INSERT INTO ma_config_bucket_member " +
                        "(bucket_id, account_type, site_user_id, from_soft_id, user_account, permission, status, add_time) " +
                        "VALUES (?, ?, ?, ?, ?, ?, 1, ?)",
                bucketId, type, siteId, softId, account, perm, now());
        return Map.of("id", lastInsertId(), "updated", false);
    }

    private List<Map<String, Object>> listKeysRaw(int bucketId) {
        return jdbcTemplate.queryForList(
                "SELECT id, config_key, name, can_write, status, expire_time, use_count, last_use_time, add_time, created_by " +
                        "FROM ma_config_bucket_key WHERE bucket_id = ? ORDER BY id DESC LIMIT 100", bucketId);
    }

    private Map<String, Object> createKeyRaw(int bucketId, String name, Long expireTime, boolean canWrite, String createdBy) {
        adminGetBucket(bucketId);
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM ma_config_bucket_key WHERE bucket_id = ? AND status = 1", Integer.class, bucketId);
        if (count != null && count >= 20) {
            throw BucketException.forbidden("单个配置桶最多 20 个有效 Key，请先撤销旧 Key");
        }
        long expire = expireTime == null ? -1L : expireTime;
        if (expire != -1 && expire <= now()) {
            throw BucketException.badRequest("过期时间必须晚于当前时间，或填 -1 表示永不过期");
        }
        String label = name == null || name.trim().isEmpty() ? "默认配置" : name.trim();
        String key = "cbk_" + randomString(32);
        jdbcTemplate.update("INSERT INTO ma_config_bucket_key " +
                        "(bucket_id, config_key, name, can_write, status, expire_time, use_count, last_use_time, add_time, created_by) " +
                        "VALUES (?, ?, ?, ?, 1, ?, 0, 0, ?, ?)",
                bucketId, key, label.substring(0, Math.min(128, label.length())), canWrite ? 1 : 0,
                expire, now(), str(createdBy));
        return Map.of("id", lastInsertId(), "configKey", key, "expireTime", expire, "canWrite", canWrite);
    }

    private List<Map<String, Object>> listLogsRaw(int bucketId) {
        return jdbcTemplate.queryForList(
                "SELECT id, bucket_id, account_type, account_key, action, ip, detail, add_time " +
                        "FROM ma_config_bucket_log WHERE bucket_id = ? ORDER BY id DESC LIMIT 100", bucketId);
    }

    private static String validateContent(String content, String contentType) {
        String value = content == null ? "" : content;
        if (value.length() > MAX_CONTENT_LENGTH) {
            throw BucketException.badRequest("配置内容不能超过 2MB");
        }
        if ("json".equalsIgnoreCase(contentType) && !value.trim().isEmpty()) {
            try {
                JSON.parse(value);
            } catch (Exception e) {
                throw BucketException.badRequest("JSON 格式不合法：" + e.getMessage());
            }
        }
        return value;
    }

    private static String normalizeContentType(String contentType) {
        return "text".equalsIgnoreCase(contentType) ? "text" : "json";
    }

    private static String requireName(String name) {
        if (name == null || name.trim().isEmpty()) {
            throw BucketException.badRequest("配置桶名称不能为空");
        }
        String n = name.trim();
        return n.length() > 128 ? n.substring(0, 128) : n;
    }

    private static String permissionName(int permission) {
        return permission >= 3 ? "管理权限" : permission >= 2 ? "编辑权限" : "只读权限";
    }

    private static String randomString(int length) {
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            sb.append(KEY_CHARS.charAt(RANDOM.nextInt(KEY_CHARS.length())));
        }
        return sb.toString();
    }

    private int lastInsertId() {
        Long id = jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        return id == null ? 0 : id.intValue();
    }

    private static int now() {
        return (int) (System.currentTimeMillis() / 1000);
    }

    private static int toInt(Object value, int defaultValue) {
        return value instanceof Number number ? number.intValue() : defaultValue;
    }

    private static long toLong(Object value, long defaultValue) {
        return value instanceof Number number ? number.longValue() : defaultValue;
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }
}

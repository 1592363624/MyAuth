package cn.daenx.myauth.configbucket;

import cn.daenx.myauth.main.enums.SoftEnums;
import cn.daenx.myauth.util.IpUtil;
import cn.daenx.myauth.util.RedisUtil;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.DigestUtils;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 配置桶身份认证。
 *
 * 支持三类账号，登录后统一签发 cb_ 会话 token：
 * 1. 网站账号：ma_site_user，用户名 + 密码（与软件无关）；
 * 2. 管理员账号：ma_admin，用户名 + 密码，仅进入配置桶，权限按桶成员分配；
 * 3. 软件账号：skey + 账号 + 密码/卡密，复用既有 ma_user 体系。
 *
 * @author Shell
 */
@Slf4j
@Service
public class BucketAuthService {

    private static final String SESSION_PREFIX = "cb_";
    private static final String SESSION_KEY_PREFIX = "bucket:session:";

    @Resource
    private RedisUtil redisUtil;
    @Resource
    private JdbcTemplate jdbcTemplate;
    @Resource
    private BucketSettingsService settings;
    @Resource
    private BucketGuard guard;

    // ------------------------------------------------------------------
    // 网站账号
    // ------------------------------------------------------------------

    public Map<String, Object> registerSite(String username, String pass, String nickname,
                                            String email, String phone, HttpServletRequest request) {
        if (!settings.isEnabled()) {
            throw BucketException.forbidden("配置桶模块已关闭");
        }
        guard.checkLoginRate(request);
        String user = username == null ? "" : username.trim();
        String password = pass == null ? "" : pass;
        if (user.length() < 3 || user.length() > 64) {
            throw BucketException.badRequest("账号长度需为 3-64 个字符");
        }
        if (!user.matches("[A-Za-z0-9_.-]+")) {
            throw BucketException.badRequest("账号只能包含字母、数字、下划线、点和短横线");
        }
        if (password.length() < 6 || password.length() > 64) {
            throw BucketException.badRequest("密码长度需为 6-64 个字符");
        }
        Integer exists = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM ma_site_user WHERE username = ?", Integer.class, user);
        if (exists != null && exists > 0) {
            throw BucketException.conflict("该账号已被注册");
        }
        String salt = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        String hash = hashPassword(password, salt);
        String name = nickname == null || nickname.trim().isEmpty() ? user : nickname.trim();
        jdbcTemplate.update("INSERT INTO ma_site_user (username, pass_hash, salt, nickname, email, phone, status, last_ip, last_time, add_time) " +
                        "VALUES (?, ?, ?, ?, ?, ?, 1, ?, 0, ?)",
                user, hash, salt, name.substring(0, Math.min(64, name.length())),
                str(email), str(phone), IpUtil.getIpAddr(request), now());
        guard.log(0, BucketPrincipal.TYPE_SITE, user, "register", request, "网站账号注册");
        return Map.of("id", lastInsertId(), "username", user, "nickname", name);
    }

    /** 网站账号登录，签发配置桶会话 token */
    public Map<String, Object> loginSite(String username, String pass, HttpServletRequest request) {
        if (!settings.isEnabled()) {
            throw BucketException.forbidden("配置桶模块已关闭");
        }
        if (username == null || username.trim().isEmpty() || pass == null || pass.isEmpty()) {
            throw BucketException.badRequest("账号和密码不能为空");
        }
        guard.checkLoginRate(request);
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT id, username, pass_hash, salt, status FROM ma_site_user WHERE username = ?", username.trim());
        if (rows.isEmpty()) {
            throw BucketException.unauthorized("账号不存在");
        }
        Map<String, Object> row = rows.get(0);
        if (!hashPassword(pass, str(row.get("salt"))).equals(str(row.get("pass_hash")))) {
            throw BucketException.unauthorized("密码错误");
        }
        if (toInt(row.get("status"), 1) == 0) {
            throw BucketException.forbidden("账号已被禁用");
        }

        BucketPrincipal principal = new BucketPrincipal();
        principal.setAccountType(BucketPrincipal.TYPE_SITE);
        principal.setSiteUserId(toInt(row.get("id"), 0));
        principal.setUserAccount(username.trim());
        principal.setUsername(str(row.get("username")));
        principal.setIp(IpUtil.getIpAddr(request));
        jdbcTemplate.update("UPDATE ma_site_user SET last_time = ?, last_ip = ? WHERE id = ?",
                now(), principal.getIp(), principal.getSiteUserId());
        guard.log(0, principal.getAccountType(), principal.accountKey(), "login", request, "网站账号登录");
        return issueToken(principal);
    }

    // ------------------------------------------------------------------
    // 管理员账号
    // ------------------------------------------------------------------

    /** 管理员账号登录配置桶（权限按桶成员分配，不继承后台管理员权限），签发配置桶会话 token */
    public Map<String, Object> loginAdmin(String username, String pass, HttpServletRequest request) {
        if (!settings.isEnabled()) {
            throw BucketException.forbidden("配置桶模块已关闭");
        }
        if (username == null || username.trim().isEmpty() || pass == null || pass.isEmpty()) {
            throw BucketException.badRequest("账号和密码不能为空");
        }
        guard.checkLoginRate(request);
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT id, user, pass, status FROM ma_admin WHERE user = ?", username.trim());
        if (rows.isEmpty()) {
            throw BucketException.unauthorized("账号不存在");
        }
        Map<String, Object> row = rows.get(0);
        if (!str(row.get("pass")).equals(pass)) {
            throw BucketException.unauthorized("密码错误");
        }
        if (toInt(row.get("status"), 1) == 0) {
            throw BucketException.forbidden("账号已被禁用");
        }

        BucketPrincipal principal = new BucketPrincipal();
        principal.setAccountType(BucketPrincipal.TYPE_ADMIN);
        principal.setSiteUserId(toInt(row.get("id"), 0));
        principal.setUsername(str(row.get("user")));
        principal.setIp(IpUtil.getIpAddr(request));
        guard.log(0, principal.getAccountType(), principal.accountKey(), "login", request, "管理员账号登录配置桶");
        return issueToken(principal);
    }

    // ------------------------------------------------------------------
    // 软件账号
    // ------------------------------------------------------------------

    /** 软件账号登录，签发配置桶会话 token */
    public Map<String, Object> loginSoft(String skey, String user, String pass, String ckey,
                                         HttpServletRequest request) {
        if (!settings.isEnabled()) {
            throw BucketException.forbidden("配置桶模块已关闭");
        }
        SoftAccount soft = verifySoftAccount(skey, user, pass, ckey, request);
        BucketPrincipal principal = new BucketPrincipal();
        principal.setAccountType(BucketPrincipal.TYPE_SOFT);
        principal.setFromSoftId(soft.softId);
        principal.setUserAccount(soft.user);
        principal.setUsername(soft.user);
        principal.setIp(IpUtil.getIpAddr(request));
        guard.log(0, principal.getAccountType(), principal.accountKey(), "login", request, "软件账号登录配置桶");
        return issueToken(principal);
    }

    /** 校验软件账号（supply 给绑定接口复用），返回软件 id + 账号 */
    public SoftAccount verifySoftAccount(String skey, String user, String pass, String ckey,
                                         HttpServletRequest request) {
        Map<String, Object> soft = findSoft(skey);
        int softId = toInt(soft.get("id"), 0);
        String softSkey = str(soft.get("skey"));
        checkSoftStatus(toInt(soft.get("status"), 1));
        String account = user == null ? "" : user.trim();
        if (account.isEmpty()) {
            throw BucketException.badRequest("账号不能为空");
        }
        if ((pass == null || pass.isEmpty()) && (ckey == null || ckey.isEmpty())) {
            throw BucketException.badRequest("密码和卡密不能都为空");
        }
        guard.checkLoginRate(request);
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT user, pass, ckey, auth_time FROM ma_user WHERE user = ? AND from_soft_id = ?",
                account, softId);
        if (rows.isEmpty()) {
            throw BucketException.unauthorized("账号不存在");
        }
        Map<String, Object> row = rows.get(0);
        String dbPass = str(row.get("pass"));
        String dbCkey = str(row.get("ckey"));
        if (!(dbPass.isEmpty() && dbCkey.isEmpty())) {
            if (pass != null && !pass.isEmpty() && !pass.equals(dbPass)) {
                throw BucketException.unauthorized("密码错误");
            }
            if (ckey != null && !ckey.isEmpty() && !ckey.equals(dbCkey)) {
                throw BucketException.unauthorized("卡密错误");
            }
            if ((pass == null || pass.isEmpty()) && (ckey == null || ckey.isEmpty())) {
                throw BucketException.unauthorized("密码或卡密错误");
            }
        }
        if (row.get("auth_time") != null) {
            int authTime = ((Number) row.get("auth_time")).intValue();
            if (authTime != -1 && authTime < now()) {
                throw BucketException.forbidden("授权已到期");
            }
        }
        checkBan(softId, account);
        return new SoftAccount(softId, softSkey, account);
    }

    // ------------------------------------------------------------------
    // token 校验
    // ------------------------------------------------------------------

    public BucketPrincipal authenticate(String token) {
        if (!settings.isEnabled()) {
            throw BucketException.forbidden("配置桶模块已关闭");
        }
        if (token == null || token.trim().isEmpty()) {
            throw BucketException.unauthorized("缺少token，请先登录");
        }
        String key = token.trim();
        Object cached = key.startsWith(SESSION_PREFIX) ? redisUtil.get(SESSION_KEY_PREFIX + key) : null;
        if (!(cached instanceof BucketPrincipal principal)) {
            throw BucketException.unauthorized("登录状态已失效，请重新登录");
        }
        // 账号状态变更立即影响已有会话
        if (BucketPrincipal.TYPE_SITE.equals(principal.getAccountType())) {
            List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                    "SELECT status FROM ma_site_user WHERE id = ?", principal.getSiteUserId());
            if (rows.isEmpty() || toInt(rows.get(0).get("status"), 1) == 0) {
                throw BucketException.forbidden("账号不存在或已被禁用");
            }
        } else if (BucketPrincipal.TYPE_ADMIN.equals(principal.getAccountType())) {
            List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                    "SELECT status FROM ma_admin WHERE id = ?", principal.getSiteUserId());
            if (rows.isEmpty() || toInt(rows.get(0).get("status"), 1) == 0) {
                throw BucketException.forbidden("账号不存在或已被禁用");
            }
        } else {
            Map<String, Object> soft = findSoftById(principal.getFromSoftId());
            checkSoftStatus(toInt(soft.get("status"), 1));
            List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                    "SELECT auth_time FROM ma_user WHERE user = ? AND from_soft_id = ?",
                    principal.getUserAccount(), principal.getFromSoftId());
            if (rows.isEmpty()) {
                throw BucketException.forbidden("账号不存在或已被禁用");
            }
            Object auth = rows.get(0).get("auth_time");
            if (auth != null) {
                int authTime = ((Number) auth).intValue();
                if (authTime != -1 && authTime < now()) {
                    throw BucketException.forbidden("授权已到期");
                }
            }
            checkBan(principal.getFromSoftId(), principal.getUserAccount());
        }
        principal.setToken(key);
        return principal;
    }

    private Map<String, Object> issueToken(BucketPrincipal principal) {
        long ttl = settings.getSessionTtl();
        String token = SESSION_PREFIX + UUID.randomUUID().toString().replace("-", "")
                + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        principal.setExpireTime(now() + ttl);
        redisUtil.set(SESSION_KEY_PREFIX + token, principal, ttl);
        return Map.of(
                "token", token,
                "accountType", principal.getAccountType(),
                "user", principal.displayName(),
                "expireTime", principal.getExpireTime(),
                "expireIn", ttl);
    }

    private Map<String, Object> findSoft(String skey) {
        if (skey == null || skey.trim().isEmpty()) {
            throw BucketException.badRequest("请选择软件");
        }
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT id, skey, status FROM ma_soft WHERE skey = ?", skey.trim());
        if (rows.isEmpty()) {
            throw BucketException.unauthorized("软件不存在");
        }
        return rows.get(0);
    }

    private Map<String, Object> findSoftById(int softId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT id, skey, status FROM ma_soft WHERE id = ?", softId);
        if (rows.isEmpty()) {
            throw BucketException.unauthorized("软件不存在");
        }
        return rows.get(0);
    }

    private static void checkSoftStatus(int status) {
        if (status == Integer.valueOf(SoftEnums.STATUS_DISABLE.getCode())) {
            throw BucketException.forbidden("软件已停用");
        }
        if (status == Integer.valueOf(SoftEnums.STATUS_FIX.getCode())) {
            throw BucketException.forbidden("软件维护中");
        }
    }

    private void checkBan(int softId, String user) {
        Object ban = redisUtil.get("ban:" + user + "-" + 3 + "-" + 0);
        if (ban == null) {
            ban = redisUtil.get("ban:" + user + "-" + 3 + "-" + softId);
        }
        if (ban != null) {
            throw BucketException.forbidden("账号已被封禁");
        }
    }

    private static String hashPassword(String pass, String salt) {
        return DigestUtils.md5DigestAsHex((salt + pass).getBytes(StandardCharsets.UTF_8));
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

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }

    /** 软件账号校验结果 */
    public static record SoftAccount(int softId, String skey, String user) {
    }
}

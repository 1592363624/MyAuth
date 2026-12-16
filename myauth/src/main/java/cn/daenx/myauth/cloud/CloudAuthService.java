package cn.daenx.myauth.cloud;

import cn.daenx.myauth.main.entity.Soft;
import cn.daenx.myauth.main.entity.User;
import cn.daenx.myauth.main.enums.SoftEnums;
import cn.daenx.myauth.main.enums.UserEnums;
import cn.daenx.myauth.util.IpUtil;
import cn.daenx.myauth.util.MyUtils;
import cn.daenx.myauth.util.RedisUtil;
import com.alibaba.fastjson.JSONObject;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 配置云身份认证。
 *
 * 支持两类 token：
 * 1. 配置云会话 token（cs_ 前缀）：由 /cloud/login 用软件账号密码/卡密换取，适合浏览器与其他电脑；
 * 2. 客户端 SDK token：/soft/login 返回的加密 token，必须仍处于 Redis 在线状态且未过期。
 *
 * 两类身份最终都落到 (softId, user)，后续所有权限判断只基于该二元组，
 * 与软件账号体系完全一致，不引入第二套账号。
 *
 * @author Shell
 */
@Slf4j
@Service
public class CloudAuthService {

    private static final String SESSION_PREFIX = "cs_";

    @Resource
    private RedisUtil redisUtil;
    @Resource
    private JdbcTemplate jdbcTemplate;
    @Resource
    private CloudSettingsService settings;
    @Resource
    private CloudAccessGuard accessGuard;

    /** 公开登录：校验软件账号，签发配置云会话 token */
    public Map<String, Object> login(String skey, String user, String pass, String ckey,
                                     HttpServletRequest request) {
        if (!settings.isEnabled()) {
            throw new CloudException("配置云模块已关闭");
        }
        Soft soft = findSoft(skey);
        checkSoftStatus(soft);
        if (user == null || user.trim().isEmpty()) {
            throw new CloudException("账号不能为空");
        }
        if ((pass == null || pass.isEmpty()) && (ckey == null || ckey.isEmpty())) {
            throw new CloudException("密码和卡密不能都为空");
        }
        accessGuard.checkLoginRate(request);

        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT user, pass, ckey, status, auth_time FROM ma_user WHERE user = ? AND from_soft_id = ?",
                user.trim(), soft.getId());
        if (rows.isEmpty()) {
            throw CloudException.unauthorized("账号不存在");
        }
        Map<String, Object> row = rows.get(0);
        String dbPass = str(row.get("pass"));
        String dbCkey = str(row.get("ckey"));
        // 与客户端登录一致：账号本身无密码无卡密时允许直接登录
        if (!(dbPass.isEmpty() && dbCkey.isEmpty())) {
            if (pass != null && !pass.isEmpty() && !pass.equals(dbPass)) {
                throw CloudException.unauthorized("密码错误");
            }
            if (ckey != null && !ckey.isEmpty() && !ckey.equals(dbCkey)) {
                throw CloudException.unauthorized("卡密错误");
            }
            if ((pass == null || pass.isEmpty()) && (ckey == null || ckey.isEmpty())) {
                throw CloudException.unauthorized("密码或卡密错误");
            }
        }
        if (Integer.valueOf(UserEnums.STATUS_DISABLE.getCode()).equals(toInt(row.get("status"), 1))) {
            throw CloudException.forbidden("账号已被禁用");
        }
        int now = (int) (System.currentTimeMillis() / 1000);
        Object auth = row.get("auth_time");
        if (auth != null) {
            int authTime = ((Number) auth).intValue();
            if (authTime != -1 && authTime < now) {
                throw CloudException.forbidden("授权已到期");
            }
        }
        checkBan(soft.getId(), user.trim());

        CloudPrincipal principal = new CloudPrincipal();
        principal.setSoftId(soft.getId());
        principal.setSkey(soft.getSkey());
        principal.setUser(user.trim());
        principal.setSource("SESSION");
        principal.setExpireTime(now + settings.getSessionTtl());
        principal.setIp(IpUtil.getIpAddr(request));

        String token = SESSION_PREFIX + UUID.randomUUID().toString().replace("-", "")
                + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        redisUtil.set("cloud:session:" + token, principal, settings.getSessionTtl());
        accessGuard.logAccess(soft.getId(), principal.getUser(), "login", null, 0, principal.getIp(), "配置云登录");

        return Map.of(
                "token", token,
                "user", principal.getUser(),
                "expireTime", principal.getExpireTime(),
                "expireIn", settings.getSessionTtl());
    }

    /** 校验 token，返回身份；失败抛 CloudException */
    public CloudPrincipal authenticate(String token, String skey, HttpServletRequest request) {
        if (!settings.isEnabled()) {
            throw new CloudException("配置云模块已关闭");
        }
        if (token == null || token.trim().isEmpty()) {
            throw CloudException.unauthorized("缺少token，请先登录");
        }
        token = token.trim();
        CloudPrincipal principal;
        if (token.startsWith(SESSION_PREFIX)) {
            Object cached = redisUtil.get("cloud:session:" + token);
            if (!(cached instanceof CloudPrincipal session)) {
                throw CloudException.unauthorized("登录状态已失效，请重新登录");
            }
            principal = session;
        } else {
            principal = fromSdkToken(token);
        }
        if (skey != null && !skey.trim().isEmpty() && !skey.trim().equals(principal.getSkey())) {
            throw CloudException.forbidden("token与skey不匹配");
        }
        Soft soft = findSoft(principal.getSkey());
        checkSoftStatus(soft);
        checkUserState(principal.getSoftId(), principal.getUser(), token, principal.getSource());
        checkBan(principal.getSoftId(), principal.getUser());
        principal.setToken(token);
        principal.setIp(IpUtil.getIpAddr(request));
        return principal;
    }

    private CloudPrincipal fromSdkToken(String token) {
        JSONObject tokenJson;
        try {
            tokenJson = MyUtils.decUserToken(token, systemGenKey());
        } catch (Exception e) {
            throw CloudException.unauthorized("token无效，请重新登录");
        }
        if (tokenJson == null || tokenJson.getString("user") == null || tokenJson.getString("softId") == null) {
            throw CloudException.unauthorized("token无效，请重新登录");
        }
        int softId;
        try {
            softId = Integer.parseInt(tokenJson.getString("softId"));
        } catch (NumberFormatException e) {
            throw CloudException.unauthorized("token无效，请重新登录");
        }
        String user = tokenJson.getString("user");
        Object cached = redisUtil.get("user:" + softId + ":" + user + ":" + token);
        if (!(cached instanceof User onlineUser) || !token.equals(onlineUser.getToken())) {
            throw CloudException.unauthorized("用户未登录或已在其他设备下线");
        }
        int now = (int) (System.currentTimeMillis() / 1000);
        long lastTime = onlineUser.getLastTime() == null ? 0 : onlineUser.getLastTime();
        if (lastTime + UserEnums.TOKEN_VALIDITY.getCode() < now) {
            throw CloudException.unauthorized("登录状态已失效，请重新登录");
        }
        Soft soft = (Soft) redisUtil.get("id:soft:" + softId);
        if (soft == null) {
            throw CloudException.unauthorized("token对应的软件不存在");
        }
        CloudPrincipal principal = new CloudPrincipal();
        principal.setSoftId(softId);
        principal.setSkey(soft.getSkey());
        principal.setUser(user);
        principal.setSource("SDK");
        principal.setExpireTime(lastTime + UserEnums.TOKEN_VALIDITY.getCode());
        return principal;
    }

    private void checkUserState(int softId, String user, String token, String source) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT token, status, auth_time FROM ma_user WHERE user = ? AND from_soft_id = ?", user, softId);
        if (rows.isEmpty()) {
            throw CloudException.unauthorized("账号不存在");
        }
        Map<String, Object> row = rows.get(0);
        if (Integer.valueOf(UserEnums.STATUS_DISABLE.getCode()).equals(toInt(row.get("status"), 1))) {
            throw CloudException.forbidden("账号已被禁用");
        }
        Object auth = row.get("auth_time");
        if (auth != null) {
            int authTime = ((Number) auth).intValue();
            if (authTime != -1 && authTime < System.currentTimeMillis() / 1000) {
                throw CloudException.forbidden("授权已到期");
            }
        }
        // 会话 token 由服务端签发，不需要匹配 ma_user.token；SDK token 必须仍与库中一致
        if ("SDK".equals(source) && !token.equals(str(row.get("token")))) {
            throw CloudException.unauthorized("登录状态已失效，请重新登录");
        }
    }

    private Soft findSoft(String skey) {
        if (skey == null || skey.trim().isEmpty()) {
            throw new CloudException("skey不能为空");
        }
        Soft soft = (Soft) redisUtil.get("soft:" + skey.trim());
        if (soft == null) {
            throw new CloudException("skey错误");
        }
        return soft;
    }

    private void checkSoftStatus(Soft soft) {
        Integer status = soft.getStatus();
        if (Integer.valueOf(SoftEnums.STATUS_DISABLE.getCode()).equals(status)) {
            throw CloudException.forbidden("软件已停用");
        }
        if (Integer.valueOf(SoftEnums.STATUS_FIX.getCode()).equals(status)) {
            throw CloudException.forbidden("软件维护中");
        }
    }

    /** 账号封禁检查：全局（from_soft_id=0）优先，其次本软件 */
    private void checkBan(int softId, String user) {
        Object ban = redisUtil.get("ban:" + user + "-" + 3 + "-" + 0);
        if (ban == null) {
            ban = redisUtil.get("ban:" + user + "-" + 3 + "-" + softId);
        }
        if (ban != null) {
            throw CloudException.forbidden("账号已被封禁");
        }
    }

    @org.springframework.beans.factory.annotation.Value("${genKey}")
    private String genKey;

    private String systemGenKey() {
        return genKey;
    }

    private static int toInt(Object value, int defaultValue) {
        return value instanceof Number number ? number.intValue() : defaultValue;
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }
}

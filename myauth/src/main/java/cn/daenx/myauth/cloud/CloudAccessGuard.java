package cn.daenx.myauth.cloud;

import cn.daenx.myauth.util.IpUtil;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * 配置云访问控制：请求频率、每日流量与访问日志。
 *
 * 频率按「用户 + IP」双维度计数，任一维度超限即拒绝；流量按用户按自然日统计，
 * 流式下载前先算剩余额度，传输中最多只发送剩余额度，防止绕过限制。
 *
 * @author Shell
 */
@Slf4j
@Service
public class CloudAccessGuard {

    private static final DateTimeFormatter HOUR = DateTimeFormatter.ofPattern("yyyyMMddHH");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyyMMdd");

    @Resource
    private RedisUtilHolder redis;
    @Resource
    private CloudSettingsService settings;
    @Resource
    private JdbcTemplate jdbcTemplate;

    /** 检查用户与 IP 的每小时请求次数 */
    public void checkRate(CloudPrincipal principal, HttpServletRequest request) {
        String hour = LocalDateTime.now().format(HOUR);
        int limit = settings.getRateLimitHour();
        checkCounter("user", principal.getSoftId() + ":" + principal.getUser() + ":" + hour, limit, "请求过于频繁，请稍后再试");
        checkCounter("ip", IpUtil.getIpAddr(request) + ":" + hour, limit, "当前IP请求过于频繁，请稍后再试");
    }

    /** 登录接口未认证，只按 IP 限流 */
    public void checkLoginRate(HttpServletRequest request) {
        String hour = LocalDateTime.now().format(HOUR);
        checkCounter("login-ip", IpUtil.getIpAddr(request) + ":" + hour, settings.getRateLimitHour(),
                "登录尝试过于频繁，请稍后再试");
    }

    private void checkCounter(String scope, String key, int limit, String message) {
        try {
            String redisKey = "cloud:rate:" + scope + ":" + key;
            long count = redis.incr(redisKey, 1);
            if (count == 1) {
                redis.expire(redisKey, 7200);
            }
            if (count > limit) {
                throw CloudException.tooMany(message);
            }
        } catch (CloudException e) {
            throw e;
        } catch (Exception e) {
            // Redis 故障时放行，避免整个模块不可用；访问日志仍会记录
            log.warn("配置云限流计数失败: scope={}, msg={}", scope, e.getMessage());
        }
    }

    /** 返回该用户当日剩余可下载字节数 */
    public long remainingTraffic(int softId, String user) {
        long limit = settings.getDailyTrafficBytes();
        Object raw = redis.get("cloud:traffic:" + softId + ":" + user + ":" + LocalDate.now().format(DAY));
        long used = raw instanceof Number number ? number.longValue() : 0L;
        return Math.max(0, limit - used);
    }

    /** 实际传输完成后累计流量；计数失败只记日志，不中断下载 */
    public void consumeTraffic(int softId, String user, long bytes) {
        if (bytes <= 0) {
            return;
        }
        try {
            String key = "cloud:traffic:" + softId + ":" + user + ":" + LocalDate.now().format(DAY);
            long value = redis.incr(key, bytes);
            if (value == bytes) {
                long seconds = java.time.Duration.between(
                        LocalDateTime.now(),
                        LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault())).getSeconds() + 3600;
                redis.expire(key, seconds);
            }
        } catch (Exception e) {
            log.warn("累计配置云下载流量失败: softId={}, user={}, msg={}", softId, user, e.getMessage());
        }
    }

    /** 写访问日志；失败不影响主流程 */
    public void logAccess(int softId, String user, String action, Integer fileId, long bytes,
                          String ip, String detail) {
        try {
            jdbcTemplate.update(
                    "INSERT INTO ma_cloud_access_log (from_soft_id, user_account, action, file_id, bytes, ip, detail, add_time) " +
                            "VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                    softId, user == null ? "" : user, action, fileId, bytes,
                    ip == null ? "" : ip, detail == null ? "" : detail,
                    (int) (System.currentTimeMillis() / 1000));
        } catch (Exception e) {
            log.warn("写配置云访问日志失败: action={}, msg={}", action, e.getMessage());
        }
    }

    /**
     * 避免与 CloudAuthService 形成 Bean 循环依赖的轻量 Redis 持有者。
     * 实际注入的是项目现有 RedisUtil（此处单独声明便于未来替换为限流专用实例）。
     */
    @org.springframework.stereotype.Component
    public static class RedisUtilHolder {
        @Resource
        private cn.daenx.myauth.util.RedisUtil redisUtil;

        public long incr(String key, long delta) {
            return redisUtil.incr(key, delta);
        }

        public boolean expire(String key, long seconds) {
            return redisUtil.expire(key, seconds);
        }

        public Object get(String key) {
            return redisUtil.get(key);
        }
    }
}

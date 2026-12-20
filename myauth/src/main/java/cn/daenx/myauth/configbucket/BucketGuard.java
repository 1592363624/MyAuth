package cn.daenx.myauth.configbucket;

import cn.daenx.myauth.util.IpUtil;
import cn.daenx.myauth.util.RedisUtil;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 配置桶限流与审计日志。
 *
 * @author Shell
 */
@Slf4j
@Service
public class BucketGuard {

    private static final DateTimeFormatter HOUR = DateTimeFormatter.ofPattern("yyyyMMddHH");
    private static final String RATE_PREFIX = "bucket:rate:";

    @Resource
    private RedisUtil redisUtil;
    @Resource
    private BucketSettingsService settings;
    @Resource
    private JdbcTemplate jdbcTemplate;

    public void checkRate(BucketPrincipal principal, HttpServletRequest request) {
        String hour = LocalDateTime.now().format(HOUR);
        int limit = settings.getRateLimitHour();
        checkCounter("user", principal.getAccountType() + ":" + principal.accountKey() + ":" + hour, limit,
                "请求过于频繁，请稍后再试");
        checkCounter("ip", IpUtil.getIpAddr(request) + ":" + hour, limit,
                "当前IP请求过于频繁，请稍后再试");
    }

    public void checkLoginRate(HttpServletRequest request) {
        String hour = LocalDateTime.now().format(HOUR);
        checkCounter("login-ip", IpUtil.getIpAddr(request) + ":" + hour, settings.getRateLimitHour(),
                "登录/注册尝试过于频繁，请稍后再试");
    }

    public void checkPublicReadRate(HttpServletRequest request) {
        String hour = LocalDateTime.now().format(HOUR);
        checkCounter("public-ip", IpUtil.getIpAddr(request) + ":" + hour, settings.getRateLimitHour(),
                "读取过于频繁，请稍后再试");
    }

    public void checkPublicWriteRate(HttpServletRequest request) {
        String hour = LocalDateTime.now().format(HOUR);
        checkCounter("public-write-ip", IpUtil.getIpAddr(request) + ":" + hour, settings.getRateLimitHour(),
                "写入过于频繁，请稍后再试");
    }

    private void checkCounter(String scope, String key, int limit, String message) {
        try {
            String redisKey = RATE_PREFIX + scope + ":" + key;
            long count = redisUtil.incr(redisKey, 1);
            if (count == 1) {
                redisUtil.expire(redisKey, 7200);
            }
            if (count > limit) {
                throw BucketException.tooMany(message);
            }
        } catch (BucketException e) {
            throw e;
        } catch (Exception e) {
            log.warn("配置桶限流计数失败: scope={}, msg={}", scope, e.getMessage());
        }
    }

    public void log(int bucketId, String accountType, String accountKey, String action,
                    HttpServletRequest request, String detail) {
        log(bucketId, accountType, accountKey, action, request == null ? "" : IpUtil.getIpAddr(request), detail);
    }

    public void log(int bucketId, String accountType, String accountKey, String action,
                    String ip, String detail) {
        try {
            jdbcTemplate.update(
                    "INSERT INTO ma_config_bucket_log (bucket_id, account_type, account_key, action, ip, detail, add_time) " +
                            "VALUES (?, ?, ?, ?, ?, ?, ?)",
                    bucketId, accountType == null ? "" : accountType,
                    accountKey == null ? "" : accountKey, action,
                    ip == null ? "" : ip, detail == null ? "" : detail,
                    (int) (System.currentTimeMillis() / 1000));
        } catch (Exception e) {
            log.warn("写配置桶日志失败: action={}, msg={}", action, e.getMessage());
        }
    }
}

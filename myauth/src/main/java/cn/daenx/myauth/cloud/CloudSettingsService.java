package cn.daenx.myauth.cloud;

import cn.daenx.myauth.main.entity.Config;
import cn.daenx.myauth.main.mapper.ConfigMapper;
import cn.daenx.myauth.util.RedisUtil;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.nio.file.Paths;

/**
 * 配置云运行配置单一入口。
 *
 * 与 DownloadSettingsService 一致：配置来自 ma_config，后台修改后立即刷新 Redis 缓存，
 * 不写 GitHub Secret、不需要重新部署。字段为空时回退到默认值，保证老库可直接启动。
 *
 * @author Shell
 */
@Slf4j
@Service
public class CloudSettingsService {

    public static final String DEFAULT_DIR = "./cloudfiles";
    public static final String DEFAULT_URL_PREFIX = "/myauth/cloud/s/";
    public static final int DEFAULT_MAX_FILE_MB = 10;
    public static final int DEFAULT_QUOTA_MB = 100;
    public static final int DEFAULT_DAILY_TRAFFIC_MB = 512;
    public static final int DEFAULT_RATE_LIMIT_HOUR = 300;
    public static final int DEFAULT_SESSION_TTL = 7200;
    public static final int DEFAULT_TICKET_TTL = 600;

    @Resource
    private RedisUtil redisUtil;
    @Resource
    private ConfigMapper configMapper;

    private Config current() {
        try {
            Object cached = redisUtil.get("config");
            if (cached instanceof Config config) {
                return config;
            }
            Config config = configMapper.selectById(1);
            if (config != null) {
                redisUtil.set("config", config);
            }
            return config;
        } catch (Exception e) {
            log.warn("读取配置云设置失败，使用默认值: {}", e.getMessage());
            return null;
        }
    }

    public boolean isEnabled() {
        Config config = current();
        return config == null || config.getCloudEnabled() == null || config.getCloudEnabled() == 1;
    }

    public boolean isUploadAudit() {
        Config config = current();
        return config != null && Integer.valueOf(1).equals(config.getCloudUploadAudit());
    }

    public boolean isDownloadAudit() {
        Config config = current();
        return config != null && Integer.valueOf(1).equals(config.getCloudDownloadAudit());
    }

    public String getStorageDir() {
        Config config = current();
        String value = config == null ? null : config.getCloudDir();
        return value == null || value.trim().isEmpty() ? DEFAULT_DIR : value.trim();
    }

    public String getUrlPrefix() {
        Config config = current();
        String value = config == null ? null : config.getCloudUrlPrefix();
        return value == null || value.trim().isEmpty() ? DEFAULT_URL_PREFIX : value.trim();
    }

    public long getMaxFileBytes() {
        return mbToBytes(intValue(current() == null ? null : current().getCloudMaxFileSizeMb(), DEFAULT_MAX_FILE_MB));
    }

    public long getUserQuotaBytes() {
        return mbToBytes(intValue(current() == null ? null : current().getCloudUserQuotaMb(), DEFAULT_QUOTA_MB));
    }

    public long getDailyTrafficBytes() {
        return mbToBytes(intValue(current() == null ? null : current().getCloudDailyTrafficMb(), DEFAULT_DAILY_TRAFFIC_MB));
    }

    public int getRateLimitHour() {
        return intValue(current() == null ? null : current().getCloudRateLimitHour(), DEFAULT_RATE_LIMIT_HOUR);
    }

    public long getSessionTtl() {
        return intValue(current() == null ? null : current().getCloudSessionTtl(), DEFAULT_SESSION_TTL);
    }

    public long getTicketTtl() {
        return intValue(current() == null ? null : current().getCloudTicketTtl(), DEFAULT_TICKET_TTL);
    }

    /** 存储目录绝对路径（禁止越界校验在 CloudFileService 内完成） */
    public java.nio.file.Path resolveBaseDir() {
        return Paths.get(getStorageDir()).toAbsolutePath().normalize();
    }

    private static int intValue(Integer value, int defaultValue) {
        return value == null || value <= 0 ? defaultValue : value;
    }

    private static long mbToBytes(int mb) {
        return mb * 1024L * 1024L;
    }
}

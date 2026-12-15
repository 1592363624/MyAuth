package cn.daenx.myauth.main.service;

import cn.daenx.myauth.main.entity.Config;
import cn.daenx.myauth.main.mapper.ConfigMapper;
import cn.daenx.myauth.util.RedisUtil;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 下载相关运行配置的单一读取入口（来源：系统设置 ma_config，Redis 缓存 config）。
 *
 * 设计动机：存储目录、下载链接前缀、下载页地址、票据有效期都不是机密，
 * 不应放在 GitHub Secret / 外部 yml 里（每次调整都要改 Secret 并重新部署）。
 * 这些配置统一在后台「系统设置 → 下载设置」修改，保存后立即生效（editConfig 会刷新 Redis）。
 * 字段为空时回退到代码默认值，保证老数据/首次启动可用。
 *
 * @author Shell
 */
@Slf4j
@Service
public class DownloadSettingsService {

    public static final String DEFAULT_DIR = "./files";
    public static final String DEFAULT_URL_PREFIX = "/myauth/dl/file/";
    public static final String DEFAULT_PAGE_BASE = "/";
    public static final int DEFAULT_TICKET_TTL_SECONDS = 3600;

    @Resource
    private RedisUtil redisUtil;
    @Resource
    private ConfigMapper configMapper;

    private Config currentConfig() {
        try {
            Object cached = redisUtil.get("config");
            if (cached instanceof Config) {
                return (Config) cached;
            }
            Config config = configMapper.selectById(1);
            if (config != null) {
                redisUtil.set("config", config);
            }
            return config;
        } catch (Exception e) {
            log.warn("读取下载配置失败，使用默认值: {}", e.getMessage());
            return null;
        }
    }

    /** 安装包存储目录（绝对化后返回） */
    public String getStorageDir() {
        Config config = currentConfig();
        String value = config == null ? null : config.getDlDir();
        return blankToDefault(value, DEFAULT_DIR);
    }

    /** 下载接口前缀（不含票据） */
    public String getUrlPrefix() {
        Config config = currentConfig();
        String value = config == null ? null : config.getDlUrlPrefix();
        return blankToDefault(value, DEFAULT_URL_PREFIX);
    }

    /** 公开下载页站点根地址前缀 */
    public String getPageBase() {
        Config config = currentConfig();
        String value = config == null ? null : config.getDlPageBase();
        return blankToDefault(value, DEFAULT_PAGE_BASE);
    }

    /** 登录下载票据有效期（秒） */
    public long getTicketTtlSeconds() {
        Config config = currentConfig();
        Integer value = config == null ? null : config.getDlTicketTtl();
        if (value == null || value <= 0) {
            return DEFAULT_TICKET_TTL_SECONDS;
        }
        return value;
    }

    private static String blankToDefault(String value, String defaultValue) {
        return value == null || value.trim().isEmpty() ? defaultValue : value.trim();
    }
}

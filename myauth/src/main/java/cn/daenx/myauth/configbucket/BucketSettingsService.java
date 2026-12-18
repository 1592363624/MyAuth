package cn.daenx.myauth.configbucket;

import cn.daenx.myauth.main.entity.Config;
import cn.daenx.myauth.main.mapper.ConfigMapper;
import cn.daenx.myauth.util.RedisUtil;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 配置桶运行参数，来自 ma_config，后台保存后立即刷新缓存。
 *
 * @author Shell
 */
@Slf4j
@Service
public class BucketSettingsService {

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
            log.warn("读取配置桶参数失败，使用默认值: {}", e.getMessage());
            return null;
        }
    }

    public boolean isEnabled() {
        Config config = current();
        return config == null || config.getBucketEnabled() == null || config.getBucketEnabled() == 1;
    }

    public int getSessionTtl() {
        Integer value = current() == null ? null : current().getBucketSessionTtl();
        return value == null || value <= 0 ? 7200 : value;
    }

    public int getRateLimitHour() {
        Integer value = current() == null ? null : current().getBucketRateLimitHour();
        return value == null || value <= 0 ? 300 : value;
    }
}

package cn.daenx.myauth.main.controller.web;

import io.swagger.v3.oas.annotations.tags.Tag;

import cn.daenx.myauth.base.annotation.AdminLogin;
import cn.daenx.myauth.main.service.IConfigService;
import cn.daenx.myauth.util.CheckUtils;
import cn.daenx.myauth.base.annotation.NoEncryptNoSign;
import cn.daenx.myauth.base.vo.Result;
import cn.daenx.myauth.main.entity.Config;
import com.alibaba.fastjson.JSONObject;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;

/**
 * 前端web使用的API接口
 *
 * @author DaenMax
 */
@Slf4j
@RestController
@Tag(name = "系统配置")
@RequestMapping("/web")
public class ConfigController {
    @Resource
    private IConfigService configService;


    /**
     * 修改系统设置
     *
     * @param request
     * @return
     */
    @NoEncryptNoSign
    @AdminLogin(is_admin = true)
    @PostMapping("editConfig")
    public Result editConfig(HttpServletRequest request) {
        JSONObject jsonObject = (JSONObject) request.getAttribute("json");
        Config config = jsonObject.toJavaObject(Config.class);
        if (CheckUtils.isObjectEmpty(config)) {
            return Result.error("参数错误");
        }
        if (CheckUtils.isObjectEmpty(config.getSeoTitle()) && CheckUtils.isObjectEmpty(config.getSeoKeywords()) && CheckUtils.isObjectEmpty(config.getSeoDescription())
                && CheckUtils.isObjectEmpty(config.getOpenApiKey())
                && CheckUtils.isObjectEmpty(config.getDlDir()) && CheckUtils.isObjectEmpty(config.getDlUrlPrefix())
                && CheckUtils.isObjectEmpty(config.getDlPageBase()) && CheckUtils.isObjectEmpty(config.getDlTicketTtl())
                && CheckUtils.isObjectEmpty(config.getCloudDir()) && CheckUtils.isObjectEmpty(config.getCloudUrlPrefix())
                && CheckUtils.isObjectEmpty(config.getCloudEnabled())
                && CheckUtils.isObjectEmpty(config.getCloudUploadAudit()) && CheckUtils.isObjectEmpty(config.getCloudDownloadAudit())
                && CheckUtils.isObjectEmpty(config.getCloudMaxFileSizeMb()) && CheckUtils.isObjectEmpty(config.getCloudUserQuotaMb())
                && CheckUtils.isObjectEmpty(config.getCloudDailyTrafficMb()) && CheckUtils.isObjectEmpty(config.getCloudRateLimitHour())
                && CheckUtils.isObjectEmpty(config.getCloudSessionTtl()) && CheckUtils.isObjectEmpty(config.getCloudTicketTtl())) {
            return Result.error("参数不能全部为空");
        }
        if (config.getDlTicketTtl() != null && config.getDlTicketTtl() <= 0) {
            return Result.error("下载票据有效期必须大于0秒");
        }
        if (config.getCloudMaxFileSizeMb() != null && config.getCloudMaxFileSizeMb() <= 0) {
            return Result.error("配置云单文件大小上限必须大于0MB");
        }
        if (config.getCloudUserQuotaMb() != null && config.getCloudUserQuotaMb() <= 0) {
            return Result.error("配置云用户配额必须大于0MB");
        }
        if (config.getCloudDailyTrafficMb() != null && config.getCloudDailyTrafficMb() <= 0) {
            return Result.error("配置云每日流量上限必须大于0MB");
        }
        if (config.getCloudRateLimitHour() != null && config.getCloudRateLimitHour() <= 0) {
            return Result.error("配置云每小时请求次数必须大于0");
        }
        if (config.getCloudSessionTtl() != null && config.getCloudSessionTtl() <= 0) {
            return Result.error("配置云会话有效期必须大于0秒");
        }
        if (config.getCloudTicketTtl() != null && config.getCloudTicketTtl() <= 0) {
            return Result.error("配置云下载票据有效期必须大于0秒");
        }
        return configService.editConfig(config);
    }


    /**
     * 获取系统设置
     *
     * @param request
     * @return
     */
    @NoEncryptNoSign
    @AdminLogin(is_admin = true)
    @GetMapping("getConfig")
    public Result getConfig(HttpServletRequest request) {
        return configService.getConfig();
    }


}

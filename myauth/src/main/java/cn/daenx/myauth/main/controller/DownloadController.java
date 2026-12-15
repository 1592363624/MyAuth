package cn.daenx.myauth.main.controller;

import cn.daenx.myauth.base.vo.Result;
import cn.daenx.myauth.main.service.DownloadService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.Map;

/**
 * 公开下载接口（不走管理员鉴权拦截器，路径 /dl/** 不在拦截器匹配范围内）。
 *
 * - GET  /dl/softwares           查询可下载的软件与版本列表（公开）
 * - POST /dl/login               需登录下载的软件：终端用户登录换取下载票据（公开）
 * - GET  /dl/file/{storedName}   下载安装包（流式 + Range 断点续传 + 下载计数；
 *                                软件开启登录验证时需带 ?ticket=...）
 *
 * 注意：本控制器没有 @NoEncryptNoSign 标记且不经过 AdminAuthInterceptor，
 * MyResponseBodyAdvice 对非 Result 响应体（文件流）与缺少 obj_soft 的情况会原样返回，
 * 不影响 JSON 接口（返回 Result）与文件流输出。
 *
 * @author Shell
 */
@Slf4j
@RestController
@Tag(name = "软件下载")
public class DownloadController {

    @Resource
    private DownloadService downloadService;

    @GetMapping("/dl/softwares")
    public Result softwares(@RequestParam(value = "skey", required = false) String skey) {
        return downloadService.listSoftwares(skey);
    }

    @PostMapping("/dl/login")
    public Result login(@RequestBody(required = false) Map<String, String> body) {
        return downloadService.loginForWeb(body);
    }

    @GetMapping("/dl/file/{storedName}")
    public void downloadFile(@PathVariable("storedName") String storedName,
                             @RequestParam(value = "ticket", required = false) String ticket,
                             HttpServletRequest request,
                             HttpServletResponse response) throws IOException {
        downloadService.serveFile(storedName, ticket, request, response);
    }
}

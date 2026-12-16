package cn.daenx.myauth.cloud;

import cn.daenx.myauth.base.vo.Result;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Map;

/**
 * 配置云用户端 REST API。
 *
 * 除 @CloudPublic 标注的登录/分享直链/票据下载外，所有接口必须在请求头携带
 * token（配置云会话 token 或客户端 SDK token），可选携带 skey 做二次绑定校验。
 *
 * @author Shell
 */
@RestController
@RequestMapping("/cloud")
@Tag(name = "配置云")
public class CloudController {

    @Resource
    private CloudAuthService authService;
    @Resource
    private CloudFileService fileService;

    @CloudPublic
    @PostMapping("/login")
    public Result login(@RequestBody(required = false) Map<String, String> body, HttpServletRequest request) {
        if (body == null) {
            return Result.error("参数错误");
        }
        return Result.ok("登录成功", authService.login(body.get("skey"), body.get("user"),
                body.get("pass"), body.get("ckey"), request));
    }

    @PostMapping("/upload")
    public Result upload(@RequestParam("file") MultipartFile file,
                         @RequestParam(value = "spaceId", required = false) Integer spaceId,
                         @RequestParam(value = "description", required = false) String description,
                         @RequestParam(value = "public", required = false) Integer publicFlag,
                         @RequestParam(value = "category", required = false) String category,
                         @RequestParam(value = "title", required = false) String title,
                         @RequestParam(value = "meta", required = false) String meta,
                         HttpServletRequest request) {
        return Result.ok("上传成功", fileService.upload(principal(request), spaceId, description, file, request,
                publicFlag != null && publicFlag == 1, category, title, meta));
    }

    @GetMapping("/files")
    public Result files(@RequestParam(value = "spaceId", required = false) Integer spaceId,
                        HttpServletRequest request) {
        return Result.ok("获取成功", fileService.listFiles(principal(request), spaceId));
    }

    /** 公开文件列表（同软件内所有登录用户可见，支持分类与关键词过滤） */
    @GetMapping("/public/files")
    public Result publicFiles(@RequestParam(value = "category", required = false) String category,
                              @RequestParam(value = "keyword", required = false) String keyword,
                              @RequestParam(value = "limit", required = false) Integer limit,
                              HttpServletRequest request) {
        return Result.ok("获取成功", fileService.listPublicFiles(principal(request), category, keyword, limit));
    }

    /** 公开文件详情 */
    @GetMapping("/public/file/{id}")
    public Result publicFile(@PathVariable("id") int id, HttpServletRequest request) {
        return Result.ok("获取成功", fileService.getPublicFile(principal(request), id));
    }

    /** 登录用户直接读取文件内容（公开文件 / 本人文件 / 已授权空间文件） */
    @GetMapping("/files/{id}/content")
    public void fileContent(@PathVariable("id") int id,
                            HttpServletRequest request, HttpServletResponse response) throws IOException {
        fileService.downloadFileContent(principal(request), id, request, response);
    }

    @DeleteMapping("/file/{id}")
    public Result deleteFile(@PathVariable("id") int id, HttpServletRequest request) {
        fileService.deleteFile(principal(request), id);
        return Result.ok("删除成功");
    }

    @GetMapping("/spaces")
    public Result spaces(HttpServletRequest request) {
        return Result.ok("获取成功", fileService.listSpaces(principal(request)));
    }

    @PostMapping("/spaces")
    public Result createSpace(@RequestBody Map<String, String> body, HttpServletRequest request) {
        if (body == null) {
            return Result.error("参数错误");
        }
        return Result.ok("创建成功", fileService.createSpace(principal(request),
                body.get("name"), body.get("description")));
    }

    @PostMapping("/grants")
    public Result createGrant(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        if (body == null) {
            return Result.error("参数错误");
        }
        return Result.ok("授权成功", fileService.createGrant(principal(request),
                toInt(body.get("spaceId")), str(body.get("granteeUser")),
                toInt(body.get("permission")), toLong(body.get("expireTime"))));
    }

    @GetMapping("/grants")
    public Result grants(@RequestParam("spaceId") int spaceId, HttpServletRequest request) {
        return Result.ok("获取成功", fileService.listGrants(principal(request), spaceId));
    }

    @DeleteMapping("/grants/{id}")
    public Result deleteGrant(@PathVariable("id") long id, HttpServletRequest request) {
        fileService.deleteGrant(principal(request), id);
        return Result.ok("已撤销授权");
    }

    @PostMapping("/shares")
    public Result createShare(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        if (body == null) {
            return Result.error("参数错误");
        }
        return Result.ok("创建成功", fileService.createShare(principal(request),
                toInt(body.get("fileId")), toLong(body.get("expireTime")), toInt(body.get("maxDownloads"))));
    }

    @GetMapping("/shares")
    public Result shares(@RequestParam(value = "fileId", required = false) Integer fileId,
                         HttpServletRequest request) {
        return Result.ok("获取成功", fileService.listShares(principal(request), fileId));
    }

    @PostMapping("/shares/{id}/disable")
    public Result disableShare(@PathVariable("id") long id, HttpServletRequest request) {
        fileService.disableShare(principal(request), id);
        return Result.ok("已停用分享链接");
    }

    @PostMapping("/downloadTicket")
    public Result requestDownload(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        if (body == null) {
            return Result.error("参数错误");
        }
        return Result.ok("获取成功", fileService.requestDownload(principal(request), toInt(body.get("fileId"))));
    }

    @GetMapping("/downloadRequests")
    public Result downloadRequests(HttpServletRequest request) {
        return Result.ok("获取成功", fileService.listDownloadRequests(principal(request)));
    }

    @CloudPublic
    @GetMapping("/s/{token}")
    public void downloadByShare(@PathVariable("token") String token,
                                HttpServletRequest request, HttpServletResponse response) throws IOException {
        fileService.serveShare(token, request, response);
    }

    @CloudPublic
    @GetMapping("/dl/{ticket}")
    public void downloadByTicket(@PathVariable("ticket") String ticket,
                                 HttpServletRequest request, HttpServletResponse response) throws IOException {
        fileService.serveTicket(ticket, request, response);
    }

    private static CloudPrincipal principal(HttpServletRequest request) {
        return (CloudPrincipal) request.getAttribute("cloud_principal");
    }

    private static int toInt(Object value) {
        return value instanceof Number number ? number.intValue() : 0;
    }

    private static long toLong(Object value) {
        return value instanceof Number number ? number.longValue() : -1L;
    }

    private static String str(Object value) {
        return value == null ? "" : String.valueOf(value);
    }
}

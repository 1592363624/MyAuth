package cn.daenx.myauth.configbucket;

import cn.daenx.myauth.base.vo.Result;
import com.alibaba.fastjson.JSON;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 配置桶用户端 API。除公开接口外需在请求头携带 token。
 *
 * @author Shell
 */
@RestController
@RequestMapping("/bucket")
@Tag(name = "配置桶")
public class BucketController {

    @Resource
    private BucketAuthService authService;
    @Resource
    private BucketService service;

    @BucketPublic
    @PostMapping("/register")
    public Result register(@RequestBody(required = false) Map<String, Object> body, HttpServletRequest request) {
        if (body == null) {
            return Result.error("参数错误");
        }
        return Result.ok("注册成功", authService.registerSite(str(body.get("username")), str(body.get("pass")),
                str(body.get("nickname")), str(body.get("email")), str(body.get("phone")), request));
    }

    @BucketPublic
    @PostMapping("/login/site")
    public Result loginSite(@RequestBody(required = false) Map<String, String> body, HttpServletRequest request) {
        if (body == null) {
            return Result.error("参数错误");
        }
        return Result.ok("登录成功", authService.loginSite(body.get("username"), body.get("pass"), request));
    }

    @BucketPublic
    @PostMapping("/login/admin")
    public Result loginAdmin(@RequestBody(required = false) Map<String, String> body, HttpServletRequest request) {
        if (body == null) {
            return Result.error("参数错误");
        }
        return Result.ok("登录成功", authService.loginAdmin(body.get("username"), body.get("pass"), request));
    }

    @BucketPublic
    @PostMapping("/login/soft")
    public Result loginSoft(@RequestBody(required = false) Map<String, String> body, HttpServletRequest request) {
        if (body == null) {
            return Result.error("参数错误");
        }
        return Result.ok("登录成功", authService.loginSoft(body.get("skey"), body.get("user"),
                body.get("pass"), body.get("ckey"), request));
    }

    @BucketPublic
    @GetMapping("/public")
    public Result publicRead(@RequestParam(value = "key", required = false) String key, HttpServletRequest request) {
        return Result.ok("获取成功", service.readByKey(key, request));
    }

    /**
     * 公开 Key 写入桶内容（需读写 Key）。Key 可放 query 或 body；content 可为字符串或 JSON 对象/数组。
     */
    @BucketPublic
    @RequestMapping(value = "/public/content", method = {RequestMethod.POST, RequestMethod.PUT})
    public Result publicWrite(@RequestParam(value = "key", required = false) String key,
                              @RequestBody(required = false) Map<String, Object> body,
                              HttpServletRequest request) {
        if (body == null) {
            return Result.error("参数错误");
        }
        if (!body.containsKey("content")) {
            return Result.error("content不能为空");
        }
        String configKey = key != null && !key.trim().isEmpty() ? key : str(body.get("key"));
        Object raw = body.get("content");
        String content = raw == null ? "" : (raw instanceof String s ? s : JSON.toJSONString(raw));
        return Result.ok("保存成功", service.writeByKey(configKey, content, request));
    }

    @GetMapping("/buckets")
    public Result buckets(HttpServletRequest request) {
        return Result.ok("获取成功", service.listMyBuckets(principal(request)));
    }

    @GetMapping("/buckets/{id}")
    public Result bucket(@PathVariable("id") int id, HttpServletRequest request) {
        return Result.ok("获取成功", service.getMyBucket(principal(request), id));
    }

    @PutMapping("/buckets/{id}/content")
    public Result saveContent(@PathVariable("id") int id,
                              @RequestBody(required = false) Map<String, Object> body,
                              HttpServletRequest request) {
        if (body == null) {
            return Result.error("参数错误");
        }
        service.saveContent(principal(request), id, str(body.get("content")), request);
        return Result.ok("保存成功");
    }

    @GetMapping("/buckets/{id}/members")
    public Result members(@PathVariable("id") int id, HttpServletRequest request) {
        return Result.ok("获取成功", service.listMembers(principal(request), id));
    }

    @PostMapping("/buckets/{id}/members")
    public Result addMember(@PathVariable("id") int id,
                            @RequestBody(required = false) Map<String, Object> body,
                            HttpServletRequest request) {
        if (body == null) {
            return Result.error("参数错误");
        }
        return Result.ok("添加成功", service.addMember(principal(request), id, str(body.get("accountType")),
                toInt(body.get("siteUserId"), 0), toInt(body.get("fromSoftId"), 0),
                strOrNull(body.get("userAccount")), toInt(body.get("permission"), 1), request));
    }

    @DeleteMapping("/buckets/{id}/members/{memberId}")
    public Result removeMember(@PathVariable("id") int id, @PathVariable("memberId") int memberId,
                               HttpServletRequest request) {
        service.removeMember(principal(request), id, memberId, request);
        return Result.ok("已移除");
    }

    @GetMapping("/buckets/{id}/keys")
    public Result keys(@PathVariable("id") int id, HttpServletRequest request) {
        return Result.ok("获取成功", service.listKeys(principal(request), id));
    }

    @PostMapping("/buckets/{id}/keys")
    public Result createKey(@PathVariable("id") int id,
                            @RequestBody(required = false) Map<String, Object> body,
                            HttpServletRequest request) {
        if (body == null) {
            return Result.error("参数错误");
        }
        return Result.ok("创建成功", service.createKey(principal(request), id, str(body.get("name")),
                body.get("expireTime") == null ? null : toLong(body.get("expireTime"), -1L),
                toInt(body.get("permission"), 1), request));
    }

    @DeleteMapping("/buckets/{id}/keys/{keyId}")
    public Result revokeKey(@PathVariable("id") int id, @PathVariable("keyId") int keyId,
                            HttpServletRequest request) {
        service.revokeKey(principal(request), id, keyId, request);
        return Result.ok("已撤销");
    }

    @GetMapping("/buckets/{id}/logs")
    public Result logs(@PathVariable("id") int id, HttpServletRequest request) {
        return Result.ok("获取成功", service.listLogs(principal(request), id));
    }

    @GetMapping("/buckets/{id}/accounts")
    public Result accounts(@PathVariable("id") int id,
                           @RequestParam(value = "type", required = false) String type,
                           @RequestParam(value = "keyword", required = false) String keyword,
                           HttpServletRequest request) {
        return Result.ok("获取成功", service.candidateAccounts(principal(request), id, type, keyword, 50));
    }

    @GetMapping("/bindings")
    public Result bindings(HttpServletRequest request) {
        return Result.ok("获取成功", service.listMyBindings(principal(request)));
    }

    @PostMapping("/bindings")
    public Result bind(@RequestBody(required = false) Map<String, String> body, HttpServletRequest request) {
        if (body == null) {
            return Result.error("参数错误");
        }
        return Result.ok("绑定成功", service.bindSoftAccount(principal(request), body.get("skey"),
                body.get("user"), body.get("pass"), body.get("ckey"), request));
    }

    private static BucketPrincipal principal(HttpServletRequest request) {
        return (BucketPrincipal) request.getAttribute("bucket_principal");
    }

    private static String str(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private static String strOrNull(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static int toInt(Object value, int defaultValue) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        if (value == null || String.valueOf(value).trim().isEmpty()) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    private static long toLong(Object value, long defaultValue) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        if (value == null || String.valueOf(value).trim().isEmpty()) {
            return defaultValue;
        }
        try {
            return Long.parseLong(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }
}

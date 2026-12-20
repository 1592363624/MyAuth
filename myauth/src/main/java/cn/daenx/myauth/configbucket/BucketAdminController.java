package cn.daenx.myauth.configbucket;

import cn.daenx.myauth.base.annotation.AdminLogin;
import cn.daenx.myauth.base.annotation.NoEncryptNoSign;
import cn.daenx.myauth.base.vo.Result;
import com.alibaba.fastjson.JSONObject;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理端配置桶治理接口：建桶、分配成员、Key 管理、日志查看。
 *
 * @author Shell
 */
@RestController
@RequestMapping("/web/bucket")
@Tag(name = "配置桶管理")
public class BucketAdminController {

    @Resource
    private BucketService service;

    @NoEncryptNoSign
    @AdminLogin
    @PostMapping("/list")
    public Result list(HttpServletRequest request) {
        JSONObject json = json(request);
        if (json == null) {
            return Result.error("参数错误");
        }
        int pageIndex = json.getIntValue("pageIndex");
        int pageSize = json.getIntValue("pageSize");
        if (pageIndex <= 0 || pageSize <= 0) {
            return Result.error("页码和尺寸参数不能为空");
        }
        return Result.ok("获取成功", service.adminListBuckets(json.getString("name"), json.getInteger("status"),
                pageIndex, pageSize));
    }

    @NoEncryptNoSign
    @AdminLogin
    @PostMapping("/get")
    public Result get(HttpServletRequest request) {
        JSONObject json = json(request);
        if (json == null || json.getInteger("id") == null) {
            return Result.error("参数不全");
        }
        return Result.ok("获取成功", service.adminGetBucket(json.getIntValue("id")));
    }

    @NoEncryptNoSign
    @AdminLogin
    @PostMapping("/create")
    public Result create(HttpServletRequest request) {
        JSONObject json = json(request);
        if (json == null) {
            return Result.error("参数错误");
        }
        return Result.ok("创建成功", service.adminCreateBucket(json.getString("name"), json.getString("contentType"),
                json.getString("description"), json.getString("content"), admin(request), request));
    }

    @NoEncryptNoSign
    @AdminLogin
    @PostMapping("/update")
    public Result update(HttpServletRequest request) {
        JSONObject json = json(request);
        if (json == null || json.getInteger("id") == null) {
            return Result.error("参数不全");
        }
        service.adminUpdateBucket(json.getIntValue("id"), json.getString("name"), json.getString("contentType"),
                json.getString("description"), json.getString("content"), json.getInteger("status"),
                admin(request), request);
        return Result.ok("修改成功");
    }

    @NoEncryptNoSign
    @AdminLogin
    @PostMapping("/del")
    public Result delete(HttpServletRequest request) {
        JSONObject json = json(request);
        if (json == null || json.getInteger("id") == null) {
            return Result.error("参数不全");
        }
        service.adminDeleteBucket(json.getIntValue("id"), admin(request), request);
        return Result.ok("删除成功");
    }

    @NoEncryptNoSign
    @AdminLogin
    @PostMapping("/accounts")
    public Result accounts(HttpServletRequest request) {
        JSONObject json = json(request);
        if (json == null) {
            return Result.error("参数错误");
        }
        return Result.ok("获取成功", service.adminListAccounts(json.getString("type"), json.getString("keyword"),
                json.getIntValue("limit")));
    }

    @NoEncryptNoSign
    @AdminLogin
    @PostMapping("/members")
    public Result members(HttpServletRequest request) {
        JSONObject json = json(request);
        if (json == null || json.getInteger("bucketId") == null) {
            return Result.error("参数不全");
        }
        return Result.ok("获取成功", service.adminListMembers(json.getIntValue("bucketId")));
    }

    @NoEncryptNoSign
    @AdminLogin
    @PostMapping("/member/add")
    public Result addMember(HttpServletRequest request) {
        JSONObject json = json(request);
        if (json == null || json.getInteger("bucketId") == null) {
            return Result.error("参数不全");
        }
        return Result.ok("添加成功", service.adminAddMember(json.getIntValue("bucketId"), json.getString("accountType"),
                json.getInteger("siteUserId"), json.getInteger("fromSoftId"), json.getString("userAccount"),
                json.getInteger("permission"), admin(request), request));
    }

    @NoEncryptNoSign
    @AdminLogin
    @PostMapping("/member/del")
    public Result removeMember(HttpServletRequest request) {
        JSONObject json = json(request);
        if (json == null || json.getInteger("bucketId") == null || json.getInteger("memberId") == null) {
            return Result.error("参数不全");
        }
        service.adminRemoveMember(json.getIntValue("bucketId"), json.getIntValue("memberId"), admin(request), request);
        return Result.ok("已移除");
    }

    @NoEncryptNoSign
    @AdminLogin
    @PostMapping("/keys")
    public Result keys(HttpServletRequest request) {
        JSONObject json = json(request);
        if (json == null || json.getInteger("bucketId") == null) {
            return Result.error("参数不全");
        }
        return Result.ok("获取成功", service.adminListKeys(json.getIntValue("bucketId")));
    }

    @NoEncryptNoSign
    @AdminLogin
    @PostMapping("/key/create")
    public Result createKey(HttpServletRequest request) {
        JSONObject json = json(request);
        if (json == null || json.getInteger("bucketId") == null) {
            return Result.error("参数不全");
        }
        return Result.ok("创建成功", service.adminCreateKey(json.getIntValue("bucketId"), json.getString("name"),
                json.getLong("expireTime"), json.getInteger("permission"), admin(request), request));
    }

    @NoEncryptNoSign
    @AdminLogin
    @PostMapping("/key/revoke")
    public Result revokeKey(HttpServletRequest request) {
        JSONObject json = json(request);
        if (json == null || json.getInteger("bucketId") == null || json.getInteger("keyId") == null) {
            return Result.error("参数不全");
        }
        service.adminRevokeKey(json.getIntValue("bucketId"), json.getIntValue("keyId"), admin(request), request);
        return Result.ok("已撤销");
    }

    @NoEncryptNoSign
    @AdminLogin
    @PostMapping("/logs")
    public Result logs(HttpServletRequest request) {
        JSONObject json = json(request);
        if (json == null || json.getInteger("bucketId") == null) {
            return Result.error("参数不全");
        }
        return Result.ok("获取成功", service.adminListLogs(json.getIntValue("bucketId")));
    }

    private static JSONObject json(HttpServletRequest request) {
        return (JSONObject) request.getAttribute("json");
    }

    private static String admin(HttpServletRequest request) {
        Object account = request.getAttribute("admin_user");
        return account == null ? "admin" : String.valueOf(account);
    }
}

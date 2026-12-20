package cn.daenx.myauth.configbucket;

import cn.daenx.myauth.base.annotation.AdminLogin;
import cn.daenx.myauth.base.annotation.NoEncryptNoSign;
import cn.daenx.myauth.base.vo.Result;
import cn.daenx.myauth.main.entity.Admin;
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
 * 超级管理员可管理全部桶；普通管理员（授予了该菜单权限）按配置桶成员身份
 * 查看/编辑分配给自己的桶，权限由 ma_config_bucket_member.permission 控制。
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
    @AdminLogin(is_super_role = false)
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
        return Result.ok("获取成功", service.adminListBuckets(adminObj(request), json.getString("name"),
                json.getInteger("status"), pageIndex, pageSize));
    }

    @NoEncryptNoSign
    @AdminLogin(is_super_role = false)
    @PostMapping("/get")
    public Result get(HttpServletRequest request) {
        JSONObject json = json(request);
        if (json == null || json.getInteger("id") == null) {
            return Result.error("参数不全");
        }
        return Result.ok("获取成功", service.adminViewBucket(adminObj(request), json.getIntValue("id")));
    }

    @NoEncryptNoSign
    @AdminLogin(is_super_role = false)
    @PostMapping("/create")
    public Result create(HttpServletRequest request) {
        JSONObject json = json(request);
        if (json == null) {
            return Result.error("参数错误");
        }
        Admin admin = adminObj(request);
        if (!service.isSuperAdmin(admin)) {
            throw BucketException.forbidden("仅超级管理员可创建配置桶");
        }
        return Result.ok("创建成功", service.adminCreateBucket(json.getString("name"), json.getString("contentType"),
                json.getString("description"), json.getString("content"), adminName(request), request));
    }

    @NoEncryptNoSign
    @AdminLogin(is_super_role = false)
    @PostMapping("/update")
    public Result update(HttpServletRequest request) {
        JSONObject json = json(request);
        if (json == null || json.getInteger("id") == null) {
            return Result.error("参数不全");
        }
        Admin admin = adminObj(request);
        int id = json.getIntValue("id");
        if (service.isSuperAdmin(admin)) {
            service.adminUpdateBucket(id, json.getString("name"), json.getString("contentType"),
                    json.getString("description"), json.getString("content"), json.getInteger("status"),
                    adminName(request), request);
        } else {
            if (!json.containsKey("content")) {
                return Result.error("参数不全");
            }
            service.saveContent(service.adminPrincipal(admin), id, json.getString("content"), request);
        }
        return Result.ok("修改成功");
    }

    @NoEncryptNoSign
    @AdminLogin(is_super_role = false)
    @PostMapping("/del")
    public Result delete(HttpServletRequest request) {
        JSONObject json = json(request);
        if (json == null || json.getInteger("id") == null) {
            return Result.error("参数不全");
        }
        Admin admin = adminObj(request);
        if (!service.isSuperAdmin(admin)) {
            throw BucketException.forbidden("仅超级管理员可删除配置桶");
        }
        service.adminDeleteBucket(json.getIntValue("id"), adminName(request), request);
        return Result.ok("删除成功");
    }

    @NoEncryptNoSign
    @AdminLogin(is_super_role = false)
    @PostMapping("/accounts")
    public Result accounts(HttpServletRequest request) {
        JSONObject json = json(request);
        if (json == null) {
            return Result.error("参数错误");
        }
        Admin admin = adminObj(request);
        String type = json.getString("type");
        String keyword = json.getString("keyword");
        int limit = json.getIntValue("limit");
        if (service.isSuperAdmin(admin)) {
            return Result.ok("获取成功", service.adminListAccounts(type, keyword, limit));
        }
        int bucketId = json.getIntValue("bucketId");
        if (bucketId <= 0) {
            return Result.error("参数不全");
        }
        return Result.ok("获取成功", service.candidateAccounts(service.adminPrincipal(admin), bucketId,
                type, keyword, limit));
    }

    @NoEncryptNoSign
    @AdminLogin(is_super_role = false)
    @PostMapping("/members")
    public Result members(HttpServletRequest request) {
        JSONObject json = json(request);
        if (json == null || json.getInteger("bucketId") == null) {
            return Result.error("参数不全");
        }
        int bucketId = json.getIntValue("bucketId");
        Admin admin = adminObj(request);
        if (service.isSuperAdmin(admin)) {
            return Result.ok("获取成功", service.adminListMembers(bucketId));
        }
        return Result.ok("获取成功", service.listMembers(service.adminPrincipal(admin), bucketId));
    }

    @NoEncryptNoSign
    @AdminLogin(is_super_role = false)
    @PostMapping("/member/add")
    public Result addMember(HttpServletRequest request) {
        JSONObject json = json(request);
        if (json == null || json.getInteger("bucketId") == null) {
            return Result.error("参数不全");
        }
        int bucketId = json.getIntValue("bucketId");
        Admin admin = adminObj(request);
        if (service.isSuperAdmin(admin)) {
            return Result.ok("添加成功", service.adminAddMember(bucketId, json.getString("accountType"),
                    json.getInteger("siteUserId"), json.getInteger("fromSoftId"), json.getString("userAccount"),
                    json.getInteger("permission"), adminName(request), request));
        }
        return Result.ok("添加成功", service.addMember(service.adminPrincipal(admin), bucketId,
                json.getString("accountType"), json.getInteger("siteUserId"), json.getInteger("fromSoftId"),
                json.getString("userAccount"), json.getInteger("permission"), request));
    }

    @NoEncryptNoSign
    @AdminLogin(is_super_role = false)
    @PostMapping("/member/del")
    public Result removeMember(HttpServletRequest request) {
        JSONObject json = json(request);
        if (json == null || json.getInteger("bucketId") == null || json.getInteger("memberId") == null) {
            return Result.error("参数不全");
        }
        int bucketId = json.getIntValue("bucketId");
        int memberId = json.getIntValue("memberId");
        Admin admin = adminObj(request);
        if (service.isSuperAdmin(admin)) {
            service.adminRemoveMember(bucketId, memberId, adminName(request), request);
        } else {
            service.removeMember(service.adminPrincipal(admin), bucketId, memberId, request);
        }
        return Result.ok("已移除");
    }

    @NoEncryptNoSign
    @AdminLogin(is_super_role = false)
    @PostMapping("/keys")
    public Result keys(HttpServletRequest request) {
        JSONObject json = json(request);
        if (json == null || json.getInteger("bucketId") == null) {
            return Result.error("参数不全");
        }
        int bucketId = json.getIntValue("bucketId");
        Admin admin = adminObj(request);
        if (service.isSuperAdmin(admin)) {
            return Result.ok("获取成功", service.adminListKeys(bucketId));
        }
        return Result.ok("获取成功", service.listKeys(service.adminPrincipal(admin), bucketId));
    }

    @NoEncryptNoSign
    @AdminLogin(is_super_role = false)
    @PostMapping("/key/create")
    public Result createKey(HttpServletRequest request) {
        JSONObject json = json(request);
        if (json == null || json.getInteger("bucketId") == null) {
            return Result.error("参数不全");
        }
        int bucketId = json.getIntValue("bucketId");
        Admin admin = adminObj(request);
        if (service.isSuperAdmin(admin)) {
            return Result.ok("创建成功", service.adminCreateKey(bucketId, json.getString("name"),
                    json.getLong("expireTime"), json.getInteger("permission"), adminName(request), request));
        }
        return Result.ok("创建成功", service.createKey(service.adminPrincipal(admin), bucketId,
                json.getString("name"), json.getLong("expireTime"), json.getInteger("permission"), request));
    }

    @NoEncryptNoSign
    @AdminLogin(is_super_role = false)
    @PostMapping("/key/revoke")
    public Result revokeKey(HttpServletRequest request) {
        JSONObject json = json(request);
        if (json == null || json.getInteger("bucketId") == null || json.getInteger("keyId") == null) {
            return Result.error("参数不全");
        }
        int bucketId = json.getIntValue("bucketId");
        int keyId = json.getIntValue("keyId");
        Admin admin = adminObj(request);
        if (service.isSuperAdmin(admin)) {
            service.adminRevokeKey(bucketId, keyId, adminName(request), request);
        } else {
            service.revokeKey(service.adminPrincipal(admin), bucketId, keyId, request);
        }
        return Result.ok("已撤销");
    }

    @NoEncryptNoSign
    @AdminLogin(is_super_role = false)
    @PostMapping("/logs")
    public Result logs(HttpServletRequest request) {
        JSONObject json = json(request);
        if (json == null || json.getInteger("bucketId") == null) {
            return Result.error("参数不全");
        }
        int bucketId = json.getIntValue("bucketId");
        Admin admin = adminObj(request);
        if (service.isSuperAdmin(admin)) {
            return Result.ok("获取成功", service.adminListLogs(bucketId));
        }
        return Result.ok("获取成功", service.listLogs(service.adminPrincipal(admin), bucketId));
    }

    private static JSONObject json(HttpServletRequest request) {
        return (JSONObject) request.getAttribute("json");
    }

    private static Admin adminObj(HttpServletRequest request) {
        Object value = request.getAttribute("obj_admin");
        return value instanceof Admin ? (Admin) value : null;
    }

    private static String adminName(HttpServletRequest request) {
        Admin admin = adminObj(request);
        return admin == null || admin.getUser() == null || admin.getUser().trim().isEmpty()
                ? "admin" : admin.getUser();
    }
}

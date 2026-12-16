package cn.daenx.myauth.cloud;

import cn.daenx.myauth.base.annotation.AdminLogin;
import cn.daenx.myauth.base.annotation.NoEncryptNoSign;
import cn.daenx.myauth.base.vo.Result;
import cn.daenx.myauth.main.entity.Admin;
import com.alibaba.fastjson.JSONObject;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 配置云管理端接口（走既有管理员 token 鉴权）。
 *
 * @author Shell
 */
@RestController
@RequestMapping("/web/cloud")
@Tag(name = "配置云管理")
public class CloudAdminController {

    @Resource
    private CloudAdminService adminService;

    @NoEncryptNoSign
    @AdminLogin
    @GetMapping("/overview")
    public Result overview() {
        return Result.ok("获取成功", adminService.overview());
    }

    @NoEncryptNoSign
    @AdminLogin
    @GetMapping("/audits")
    public Result audits(@RequestParam("type") String type,
                         @RequestParam(value = "status", required = false) Integer status) {
        return Result.ok("获取成功", adminService.listAudits(type, status));
    }

    @NoEncryptNoSign
    @AdminLogin
    @PostMapping("/audit")
    public Result audit(HttpServletRequest request) {
        JSONObject json = (JSONObject) request.getAttribute("json");
        if (json == null) {
            return Result.error("参数错误");
        }
        String type = json.getString("type");
        Long id = json.getLong("id");
        Boolean approve = json.getBoolean("approve");
        if (type == null || id == null || approve == null) {
            return Result.error("参数不全");
        }
        Admin admin = (Admin) request.getAttribute("obj_admin");
        String adminUser = admin == null ? "" : admin.getUser();
        return Result.ok("审核完成", adminService.audit(type, id, approve, json.getString("remark"),
                adminUser, json.getString("source")));
    }

    @NoEncryptNoSign
    @AdminLogin
    @GetMapping("/files")
    public Result files(@RequestParam(value = "softId", required = false) Integer softId,
                        @RequestParam(value = "user", required = false) String user,
                        @RequestParam(value = "auditStatus", required = false) Integer auditStatus) {
        return Result.ok("获取成功", adminService.listFiles(softId, user, auditStatus));
    }

    @NoEncryptNoSign
    @AdminLogin
    @DeleteMapping("/file/{id}")
    public Result deleteFile(@PathVariable("id") long id, HttpServletRequest request) {
        Admin admin = (Admin) request.getAttribute("obj_admin");
        adminService.deleteFile(id, admin == null ? "" : admin.getUser());
        return Result.ok("删除成功");
    }
}

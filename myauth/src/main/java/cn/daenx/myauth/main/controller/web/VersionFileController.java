package cn.daenx.myauth.main.controller.web;

import cn.daenx.myauth.base.annotation.AdminLogin;
import cn.daenx.myauth.base.annotation.NoEncryptNoSign;
import cn.daenx.myauth.base.vo.Result;
import cn.daenx.myauth.main.entity.Admin;
import cn.daenx.myauth.main.entity.Version;
import cn.daenx.myauth.main.mapper.VersionMapper;
import cn.daenx.myauth.main.service.AdminSoftScopeService;
import cn.daenx.myauth.main.service.VersionFileService;
import cn.daenx.myauth.util.CheckUtils;
import com.alibaba.fastjson.JSONObject;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

/**
 * 版本安装包管理接口（后台使用）。
 *
 * 说明：
 * - 本控制器路径为 /file/**，会被 AdminAuthInterceptor 拦截做管理员 token 校验，
 *   但 multipart 上传请求在拦截器里跳过 JSON 请求体读取（否则请求流被消费导致文件丢失）；
 * - /file/** 已加入 MyInterceptorConfig 的拦截路径，保证 @NoEncryptNoSign 标记生效；
 * - 下载不经过后端，由 Nginx 直接映射上传目录提供直链。
 *
 * @author Shell
 */
@Slf4j
@RestController
@Tag(name = "版本安装包")
@RequestMapping("/file")
public class VersionFileController {

    @Resource
    private VersionFileService versionFileService;
    @Resource
    private VersionMapper versionMapper;
    @Resource
    private AdminSoftScopeService adminSoftScopeService;

    /**
     * 上传/替换某版本的安装包（multipart/form-data，字段 file + versionId）
     */
    @NoEncryptNoSign
    @AdminLogin(is_super_role = false)
    @PostMapping("uploadVersionFile")
    public Result uploadVersionFile(@RequestParam("versionId") Integer versionId,
                                    @RequestParam("file") MultipartFile file,
                                    HttpServletRequest request) {
        if (CheckUtils.isObjectEmpty(versionId)) {
            return Result.error("versionId不能为空");
        }
        if (file == null || file.isEmpty()) {
            return Result.error("上传文件不能为空");
        }
        Version version = versionMapper.selectById(versionId);
        if (CheckUtils.isObjectEmpty(version)) {
            return Result.error("版本不存在");
        }
        Admin admin = (Admin) request.getAttribute("obj_admin");
        adminSoftScopeService.require(admin, version.getFromSoftId());
        try {
            Map<String, Object> view = versionFileService.upload(
                    version.getFromSoftId(), version.getId(), version.getVer(), file);
            return Result.ok("上传成功", view);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("版本安装包上传失败: versionId={}, fileName={}", versionId, file.getOriginalFilename(), e);
            return Result.error("上传失败: " + e.getMessage());
        }
    }

    /**
     * 查询某版本的安装包信息（未上传时 result 为空）
     */
    @NoEncryptNoSign
    @AdminLogin(is_super_role = false)
    @PostMapping("getVersionFile")
    public Result getVersionFile(HttpServletRequest request) {
        JSONObject jsonObject = (JSONObject) request.getAttribute("json");
        Integer versionId = jsonObject.getInteger("versionId");
        if (CheckUtils.isObjectEmpty(versionId)) {
            return Result.error("versionId不能为空");
        }
        Version target = versionMapper.selectById(versionId);
        if (CheckUtils.isObjectEmpty(target)) {
            return Result.error("版本不存在");
        }
        Admin admin = (Admin) request.getAttribute("obj_admin");
        adminSoftScopeService.require(admin, target.getFromSoftId());
        return Result.ok("获取成功", versionFileService.getViewByVersionId(versionId));
    }

    /**
     * 删除某版本的安装包（记录 + 磁盘文件）
     */
    @NoEncryptNoSign
    @AdminLogin(is_super_role = false)
    @PostMapping("delVersionFile")
    public Result delVersionFile(HttpServletRequest request) {
        JSONObject jsonObject = (JSONObject) request.getAttribute("json");
        Integer versionId = jsonObject.getInteger("versionId");
        if (CheckUtils.isObjectEmpty(versionId)) {
            return Result.error("versionId不能为空");
        }
        Version target = versionMapper.selectById(versionId);
        if (CheckUtils.isObjectEmpty(target)) {
            return Result.error("版本不存在");
        }
        Admin admin = (Admin) request.getAttribute("obj_admin");
        adminSoftScopeService.require(admin, target.getFromSoftId());
        versionFileService.deleteByVersionId(versionId);
        return Result.ok("删除成功");
    }
}

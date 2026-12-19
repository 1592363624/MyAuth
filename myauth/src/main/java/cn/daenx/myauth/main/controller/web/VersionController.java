package cn.daenx.myauth.main.controller.web;

import io.swagger.v3.oas.annotations.tags.Tag;

import cn.daenx.myauth.base.annotation.AdminLogin;
import cn.daenx.myauth.main.entity.Admin;
import cn.daenx.myauth.main.service.AdminSoftScopeService;
import cn.daenx.myauth.main.service.IVersionService;
import cn.daenx.myauth.util.CheckUtils;
import cn.daenx.myauth.base.annotation.NoEncryptNoSign;
import cn.daenx.myauth.base.vo.Result;
import cn.daenx.myauth.main.entity.Msg;
import cn.daenx.myauth.base.vo.MyPage;
import cn.daenx.myauth.main.entity.Version;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;

import java.util.ArrayList;
import java.util.List;

/**
 * 前端web使用的API接口
 *
 * @author DaenMax
 */
@Slf4j
@RestController
@Tag(name = "版本管理")
@RequestMapping("/web")
public class VersionController {
    @Resource
    private IVersionService versionService;
    @Resource
    private AdminSoftScopeService adminSoftScopeService;

    /**
     * 获取版本列表
     *
     * @param request
     * @return
     */
    @NoEncryptNoSign
    @AdminLogin(is_super_role = false)
    @PostMapping("getVersionList")
    public Result getVersionList(HttpServletRequest request) {
        JSONObject jsonObject = (JSONObject) request.getAttribute("json");
        Version version = jsonObject.toJavaObject(Version.class);
        MyPage myPage = jsonObject.toJavaObject(MyPage.class);
        if (CheckUtils.isObjectEmpty(version) || CheckUtils.isObjectEmpty(myPage)) {
            return Result.error("参数错误");
        }
        if (CheckUtils.isObjectEmpty(myPage.getPageIndex()) || CheckUtils.isObjectEmpty(myPage.getPageSize())) {
            return Result.error("页码和尺寸参数不能为空");
        }
        if (CheckUtils.isObjectEmpty(version.getFromSoftId())) {
            return Result.error("fromSoftId参数不能为空");
        }
        Admin admin = (Admin) request.getAttribute("obj_admin");
        adminSoftScopeService.require(admin, version.getFromSoftId());
        return versionService.getVersionList(version, myPage);
    }

    /**
     * 查询版本，根据id或者skey
     *
     * @param request
     * @return
     */
    @NoEncryptNoSign
    @AdminLogin(is_super_role = false)
    @PostMapping("getVersion")
    public Result getVersion(HttpServletRequest request) {
        JSONObject jsonObject = (JSONObject) request.getAttribute("json");
        Version version = jsonObject.toJavaObject(Version.class);
        if (CheckUtils.isObjectEmpty(version)) {
            return Result.error("参数错误");
        }
        if (CheckUtils.isObjectEmpty(version.getId()) && CheckUtils.isObjectEmpty(version.getVkey())) {
            return Result.error("id和vkey不能全部为空");
        }
        Admin admin = (Admin) request.getAttribute("obj_admin");
        Integer targetSoftId = version.getId() != null
                ? adminSoftScopeService.softIdOfVersion(version.getId())
                : adminSoftScopeService.softIdOfVersionVkey(version.getVkey());
        adminSoftScopeService.require(admin, targetSoftId);
        return versionService.getVersion(version);
    }

    /**
     * 修改软件
     *
     * @param request
     * @return
     */
    @NoEncryptNoSign
    @AdminLogin(is_super_role = false)
    @PostMapping("updVersion")
    public Result updVersion(HttpServletRequest request) {
        JSONObject jsonObject = (JSONObject) request.getAttribute("json");
        Version version = jsonObject.toJavaObject(Version.class);
        if (CheckUtils.isObjectEmpty(version)) {
            return Result.error("参数错误");
        }
        version.setVkey(null);
        version.setFromSoftId(null);
        version.setUpdTime(null);
        if (CheckUtils.isObjectEmpty(version.getId())) {
            return Result.error("id不能为空");
        }
        if (CheckUtils.isObjectEmpty(version.getVer()) && CheckUtils.isObjectEmpty(version.getUpdLog())
                && CheckUtils.isObjectEmpty(version.getUpdType()) && CheckUtils.isObjectEmpty(version.getStatus())) {
            return Result.error("参数不能全部为空");
        }
        Admin admin = (Admin) request.getAttribute("obj_admin");
        adminSoftScopeService.require(admin, adminSoftScopeService.softIdOfVersion(version.getId()));
        return versionService.updVersion(version);
    }

    /**
     * 添加版本
     *
     * @param request
     * @return
     */
    @NoEncryptNoSign
    @AdminLogin(is_super_role = false)
    @PostMapping("addVersion")
    public Result addVersion(HttpServletRequest request) {
        JSONObject jsonObject = (JSONObject) request.getAttribute("json");
        Version version = jsonObject.toJavaObject(Version.class);
        if (CheckUtils.isObjectEmpty(version)) {
            return Result.error("参数错误");
        }
        if (CheckUtils.isObjectEmpty(version.getVer()) || CheckUtils.isObjectEmpty(version.getFromSoftId()) || CheckUtils.isObjectEmpty(version.getUpdLog())
                || CheckUtils.isObjectEmpty(version.getUpdType()) || CheckUtils.isObjectEmpty(version.getStatus())) {
            return Result.error("参数不全");
        }
        Admin admin = (Admin) request.getAttribute("obj_admin");
        adminSoftScopeService.require(admin, version.getFromSoftId());
        return versionService.addVersion(version);
    }

    /**
     * 删除版本，会同步删除用户、数据、回复、日志
     *
     * @param request
     * @return
     */
    @NoEncryptNoSign
    @AdminLogin(is_super_role = false)
    @PostMapping("delVersion")
    public Result delVersion(HttpServletRequest request) {
        JSONObject jsonObject = (JSONObject) request.getAttribute("json");
        Version version = jsonObject.toJavaObject(Version.class);
        if (CheckUtils.isObjectEmpty(version)) {
            return Result.error("参数错误");
        }
        if (CheckUtils.isObjectEmpty(version.getId())) {
            return Result.error("id不能为空");
        }
        Admin admin = (Admin) request.getAttribute("obj_admin");
        adminSoftScopeService.require(admin, adminSoftScopeService.softIdOfVersion(version.getId()));
        return versionService.delVersion(version);
    }

    /**
     * 批量修改版本状态（启用/停用）
     * 前端传入 ids 数组（JSONArray）和目标 status 字段
     *
     * @param request
     * @return
     */
    @NoEncryptNoSign
    @AdminLogin(is_super_role = false)
    @PostMapping("batchUpdVersionStatus")
    public Result batchUpdVersionStatus(HttpServletRequest request) {
        JSONObject jsonObject = (JSONObject) request.getAttribute("json");
        if (CheckUtils.isObjectEmpty(jsonObject)) {
            return Result.error("参数错误");
        }
        Integer status = jsonObject.getInteger("status");
        // 兼容两种传参：ids 直接是数组，或 ids 是 JSON 字符串
        List<Integer> idList = new ArrayList<>();
        JSONArray idsArray = jsonObject.getJSONArray("ids");
        if (idsArray != null && !idsArray.isEmpty()) {
            for (int i = 0; i < idsArray.size(); i++) {
                Object item = idsArray.get(i);
                if (item instanceof Number) {
                    idList.add(((Number) item).intValue());
                } else if (item != null) {
                    try {
                        idList.add(Integer.parseInt(item.toString()));
                    } catch (NumberFormatException e) {
                        log.warn("批量修改版本状态时存在非法 id：{}", item);
                    }
                }
            }
        }
        if (idList.isEmpty()) {
            return Result.error("请选择需要操作的版本");
        }
        Admin admin = (Admin) request.getAttribute("obj_admin");
        List<Integer> softIds = new ArrayList<>();
        for (Integer versionId : idList) {
            softIds.add(adminSoftScopeService.softIdOfVersion(versionId));
        }
        adminSoftScopeService.requireAll(admin, softIds);
        return versionService.batchUpdVersionStatus(idList, status);
    }

    /**
     * 获取版本列表_全部_简要
     *
     * @param request
     * @return
     */
    @NoEncryptNoSign
    @AdminLogin(is_super_role = false)
    @PostMapping("getVersionListEx")
    public Result getVersionListEx(HttpServletRequest request) {
        JSONObject jsonObject = (JSONObject) request.getAttribute("json");
        Version version = jsonObject.toJavaObject(Version.class);
        if (CheckUtils.isObjectEmpty(version)) {
            return Result.error("参数错误");
        }
        if (CheckUtils.isObjectEmpty(version.getFromSoftId())) {
            return Result.error("fromSoftId参数不能为空");
        }
        Admin admin = (Admin) request.getAttribute("obj_admin");
        adminSoftScopeService.require(admin, version.getFromSoftId());
        return versionService.getVersionListEx(version);
    }

    /**
     * 添加版本_同时添加回复
     *
     * @param request
     * @return
     */
    @NoEncryptNoSign
    @AdminLogin(is_super_role = false)
    @PostMapping("addVersionAndMsg")
    public Result addVersionAndMsg(HttpServletRequest request) {
        JSONObject jsonObject = (JSONObject) request.getAttribute("json");
        Version version = jsonObject.toJavaObject(Version.class);
        Msg msg = jsonObject.toJavaObject(Msg.class);
        if (CheckUtils.isObjectEmpty(version) || CheckUtils.isObjectEmpty(msg)) {
            return Result.error("参数错误");
        }
        if (CheckUtils.isObjectEmpty(version.getVer()) || CheckUtils.isObjectEmpty(version.getFromSoftId()) || CheckUtils.isObjectEmpty(version.getUpdLog())
                || CheckUtils.isObjectEmpty(version.getUpdType()) || CheckUtils.isObjectEmpty(version.getStatus())
                || CheckUtils.isObjectEmpty(msg.getKeyword()) || CheckUtils.isObjectEmpty(msg.getMsg())) {
            return Result.error("参数不全");
        }
        Admin admin = (Admin) request.getAttribute("obj_admin");
        adminSoftScopeService.require(admin, version.getFromSoftId());
        return versionService.addVersionAndMsg(version, msg);
    }

}

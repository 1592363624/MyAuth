package cn.daenx.myauth.main.service.impl;

import cn.daenx.myauth.main.entity.*;
import cn.daenx.myauth.main.mapper.*;
import cn.daenx.myauth.main.service.IVersionService;
import cn.daenx.myauth.main.service.VersionFileService;
import cn.daenx.myauth.util.CheckUtils;
import cn.daenx.myauth.util.MyUtils;
import cn.daenx.myauth.util.RedisUtil;
import cn.daenx.myauth.base.vo.MyPage;
import cn.daenx.myauth.base.vo.Result;
import cn.daenx.myauth.main.entity.*;
import cn.daenx.myauth.main.mapper.*;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.metadata.OrderItem;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import org.springframework.stereotype.Service;

import jakarta.annotation.Resource;
import java.util.*;

/**
 * <p>
 * 服务实现类
 * </p>
 *
 * @author DaenMax
 * @since 2022-01-06
 */
@Service
public class VersionServiceImpl extends ServiceImpl<VersionMapper, Version> implements IVersionService {
    @Resource
    private VersionMapper versionMapper;
    @Resource
    private SoftMapper softMapper;
    @Resource
    private UserMapper userMapper;
    @Resource
    private DataMapper dataMapper;
    @Resource
    private MsgMapper msgMapper;
    @Resource
    private PlogMapper plogMapper;
    @Resource
    private RedisUtil redisUtil;
    @Resource
    private VersionFileService versionFileService;

    /**
     * 把安装包信息写入更新检测返回的 JSON 对象（无文件时置空，保证字段稳定）
     */
    private void putFileFields(JSONObject jsonObject, Map<String, Object> fileView) {
        if (fileView != null) {
            boolean needLogin = Boolean.TRUE.equals(fileView.get("needLogin"));
            jsonObject.put("fileName", fileView.get("fileName"));
            jsonObject.put("fileSize", fileView.get("fileSize"));
            jsonObject.put("fileSha256", fileView.get("sha256"));
            jsonObject.put("needLogin", needLogin);
            // 需登录下载的软件不返回裸直链，客户端应调用 /soft/getDownloadUrl 获取带票据链接，或引导到下载页
            jsonObject.put("downloadUrl", needLogin ? "" : fileView.get("downloadUrl"));
            jsonObject.put("downloadPageUrl", fileView.get("downloadPageUrl") == null ? "" : fileView.get("downloadPageUrl"));
        } else {
            jsonObject.put("fileName", "");
            jsonObject.put("fileSize", 0L);
            jsonObject.put("fileSha256", "");
            jsonObject.put("needLogin", false);
            jsonObject.put("downloadUrl", "");
            jsonObject.put("downloadPageUrl", "");
        }
    }

    /**
     * 给版本实体补全安装包信息
     */
    private void attachFile(Version version) {
        if (version == null) {
            return;
        }
        Map<String, Object> view = versionFileService.getViewByVersionId(version.getId());
        applyFileView(version, view);
    }

    private void applyFileView(Version version, Map<String, Object> view) {
        if (version == null || view == null) {
            return;
        }
        version.setFileName((String) view.get("fileName"));
        Object size = view.get("fileSize");
        version.setFileSize(size == null ? null : ((Number) size).longValue());
        version.setFileSha256((String) view.get("sha256"));
        version.setDownloadUrl((String) view.get("downloadUrl"));
        version.setNeedLogin(Boolean.TRUE.equals(view.get("needLogin")));
        version.setDownloadPageUrl((String) view.get("downloadPageUrl"));
        Object count = view.get("downloadCount");
        version.setDownloadCount(count == null ? 0L : ((Number) count).longValue());
        Object uniqueIp = view.get("uniqueIpCount");
        version.setUniqueIpCount(uniqueIp == null ? 0L : ((Number) uniqueIp).longValue());
        Object last = view.get("lastDownloadTime");
        version.setLastDownloadTime(last == null ? null : ((Number) last).intValue());
    }

    /**
     * 检测版本更新，根据vkey
     *
     * @param versionC
     * @param soft
     * @return
     */
    @Override
    public Result checkUpdate(Version versionC, Soft soft) {
        Version version = (Version) redisUtil.get("version:" + versionC.getVkey());
        if (CheckUtils.isObjectEmpty(version)) {
            return Result.error("vkey错误");
        }
        if (!version.getFromSoftId().equals(soft.getId())) {
            return Result.error("vkey与skey不匹配");
        }
        LambdaQueryWrapper<Version> versionLambdaQueryWrapper = new LambdaQueryWrapper<>();
        versionLambdaQueryWrapper.eq(Version::getFromSoftId, version.getFromSoftId());
        versionLambdaQueryWrapper.orderBy(true, false, Version::getVer);
        List<Version> versionList = versionMapper.selectList(versionLambdaQueryWrapper);
        List<Integer> versionIds = new ArrayList<>();
        for (Version v : versionList) {
            versionIds.add(v.getId());
        }
        Map<Integer, Map<String, Object>> fileViews = versionFileService.findViewsByVersionIds(versionIds);
        JSONArray jsonArray = new JSONArray();
        for (Version version1 : versionList) {
            JSONObject jsonObject = new JSONObject();
            jsonObject.put("ver", version1.getVer());
            jsonObject.put("updLog", version1.getUpdLog());
            jsonObject.put("updTime", version1.getUpdTime());
            jsonObject.put("updType", version1.getUpdType());
            jsonObject.put("status", version1.getStatus());
            putFileFields(jsonObject, fileViews.get(version1.getId()));
            jsonArray.add(jsonObject);
            if (version1.getVer().equals(version.getVer())) {
                break;
            }
        }
        String msg = jsonArray.size() > 1 ? "检测到有新版本" : "已是最新版本";
        JSONObject jsonObject = new JSONObject();
        jsonObject.put("ver", version.getVer());
        jsonObject.put("haveNew", jsonArray.size() > 1 ? "1" : "0");
        jsonObject.put("list", jsonArray);
        return Result.ok(msg, jsonObject);
    }

    /**
     * 获取最新的一个版本
     *
     * @param soft
     * @return
     */
    @Override
    public Result getNewVersion(Soft soft) {
        LambdaQueryWrapper<Version> versionLambdaQueryWrapper = new LambdaQueryWrapper<>();
        versionLambdaQueryWrapper.eq(Version::getFromSoftId, soft.getId());
        versionLambdaQueryWrapper.orderBy(true, false, Version::getVer);
        List<Version> versionList = versionMapper.selectList(versionLambdaQueryWrapper);
        if (versionList.size() <= 0) {
            return Result.error("该软件没有任何版本");
        }
        JSONArray jsonArray = new JSONArray();
        JSONObject jsonObject = new JSONObject();
        Version newest = versionList.get(0);
        jsonObject.put("ver", newest.getVer());
        jsonObject.put("updLog", newest.getUpdLog());
        jsonObject.put("updTime", newest.getUpdTime());
        jsonObject.put("updType", newest.getUpdType());
        jsonObject.put("status", newest.getStatus());
        putFileFields(jsonObject, versionFileService.getViewByVersionId(newest.getId()));
        jsonArray.add(jsonObject);
        JSONObject jsonObject1 = new JSONObject();
        jsonObject1.put("list", jsonArray);
        return Result.ok("获取成功", jsonObject1);
    }

    /**
     * 获取版本列表
     *
     * @param versionC
     * @param myPage
     * @return
     */
    @Override
    public Result getVersionList(Version versionC, MyPage myPage) {
        Page<Version> page = new Page<>(myPage.getPageIndex(), myPage.getPageSize(), true);
        if (!CheckUtils.isObjectEmpty(myPage.getOrders())) {
            for (int i = 0; i < myPage.getOrders().size(); i++) {
                myPage.getOrders().get(i).setColumn(MyUtils.camelToUnderline(myPage.getOrders().get(i).getColumn()));
            }
            page.setOrders(myPage.getOrders());
        } else {
            OrderItem orderItem = new OrderItem();
            orderItem.setColumn("UPD_TIME");
            orderItem.setAsc(false);
            List<OrderItem> orderItems = new ArrayList<>();
            orderItems.add(orderItem);
            myPage.setOrders(orderItems);
            page.setOrders(myPage.getOrders());
        }
        IPage<Version> versionPage = versionMapper.selectPage(page, getQwVersion(versionC));
        List<Integer> pageVersionIds = new ArrayList<>();
        for (int i = 0; i < versionPage.getRecords().size(); i++) {
            Soft obj = (Soft) redisUtil.get("id:soft:" + versionPage.getRecords().get(i).getFromSoftId());
            if (!CheckUtils.isObjectEmpty(obj)) {
                versionPage.getRecords().get(i).setFromSoftName(obj.getName());
            }
            pageVersionIds.add(versionPage.getRecords().get(i).getId());
        }
        Map<Integer, Map<String, Object>> fileViews = versionFileService.findViewsByVersionIds(pageVersionIds);
        for (Version version : versionPage.getRecords()) {
            applyFileView(version, fileViews.get(version.getId()));
        }
        return Result.ok("获取成功", versionPage);
    }

    /**
     * 获取查询条件构造器
     *
     * @param version
     * @return
     */
    public LambdaQueryWrapper<Version> getQwVersion(Version version) {
        LambdaQueryWrapper<Version> LambdaQueryWrapper = new LambdaQueryWrapper<>();
        LambdaQueryWrapper.eq(!CheckUtils.isObjectEmpty(version.getFromSoftId()), Version::getFromSoftId, version.getFromSoftId());
        LambdaQueryWrapper.like(!CheckUtils.isObjectEmpty(version.getVer()), Version::getVer, version.getVer());
        LambdaQueryWrapper.eq(!CheckUtils.isObjectEmpty(version.getVkey()), Version::getVkey, version.getVkey());
        LambdaQueryWrapper.eq(!CheckUtils.isObjectEmpty(version.getUpdType()), Version::getUpdType, version.getUpdType());
        LambdaQueryWrapper.eq(!CheckUtils.isObjectEmpty(version.getStatus()), Version::getStatus, version.getStatus());
        return LambdaQueryWrapper;
    }

    /**
     * 获取版本，通过id或者vkey
     *
     * @param version
     * @return
     */
    @Override
    public Result getVersion(Version version) {
        LambdaQueryWrapper<Version> versionLambdaQueryWrapper = new LambdaQueryWrapper<>();
        versionLambdaQueryWrapper.eq(!CheckUtils.isObjectEmpty(version.getId()), Version::getId, version.getId());
        versionLambdaQueryWrapper.eq(!CheckUtils.isObjectEmpty(version.getVkey()), Version::getVkey, version.getVkey());
        Version newVersion = versionMapper.selectOne(versionLambdaQueryWrapper);
        if (CheckUtils.isObjectEmpty(newVersion)) {
            return Result.error("查询失败，未找到");
        }
        attachFile(newVersion);
        return Result.ok("查询成功", newVersion);
    }

    /**
     * 修改版本
     *
     * @param version
     * @return
     */
    @Override
    public Result updVersion(Version version) {
        int num = versionMapper.updateById(version);
        if (num <= 0) {
            return Result.error("修改失败");
        }
        Version newVersion = versionMapper.selectById(version.getId());
        redisUtil.set("version:" + newVersion.getVkey(), newVersion);
        redisUtil.set("id:version:" + newVersion.getId(), newVersion);
        return Result.ok("修改成功");
    }

    /**
     * 添加版本
     *
     * @param version
     * @return
     */
    @Override
    public Result addVersion(Version version) {
        Soft soft = softMapper.selectById(version.getFromSoftId());
        if (CheckUtils.isObjectEmpty(soft)) {
            return Result.error("fromSoftId错误");
        }
        LambdaQueryWrapper<Version> versionLambdaQueryWrapper = new LambdaQueryWrapper<>();
        versionLambdaQueryWrapper.eq(Version::getFromSoftId, version.getFromSoftId());
        versionLambdaQueryWrapper.eq(Version::getVer, version.getVer());
        Version version1 = versionMapper.selectOne(versionLambdaQueryWrapper);
        if (!CheckUtils.isObjectEmpty(version1)) {
            return Result.error("版本号已存在");
        }
        version.setUpdTime(Integer.valueOf(MyUtils.getTimeStamp()));
        if(CheckUtils.isObjectEmpty(version.getVkey())){
            version.setVkey(MyUtils.getUUID(true));
        }
        int num = versionMapper.insert(version);
        if (num <= 0) {
            return Result.error("添加失败");
        }
        redisUtil.set("version:" + version.getVkey(), version);
        redisUtil.set("id:version:" + version.getId(), version);
        return Result.ok("添加成功");
    }

    /**
     * 添加版本_同时添加回复
     *
     * @param version
     * @param msg
     * @return
     */
    @Override
    public Result addVersionAndMsg(Version version, Msg msg) {
        Soft soft = softMapper.selectById(version.getFromSoftId());
        if (CheckUtils.isObjectEmpty(soft)) {
            return Result.error("fromSoftId错误");
        }
        LambdaQueryWrapper<Version> versionLambdaQueryWrapper = new LambdaQueryWrapper<>();
        versionLambdaQueryWrapper.eq(Version::getFromSoftId, version.getFromSoftId());
        versionLambdaQueryWrapper.eq(Version::getVer, version.getVer());
        Version version1 = versionMapper.selectOne(versionLambdaQueryWrapper);
        if (!CheckUtils.isObjectEmpty(version1)) {
            return Result.error("版本号已存在");
        }
        version.setUpdTime(Integer.valueOf(MyUtils.getTimeStamp()));
        if(CheckUtils.isObjectEmpty(version.getVkey())){
            version.setVkey(MyUtils.getUUID(true));
        }
        int num = versionMapper.insert(version);
        if (num <= 0) {
            return Result.error("添加失败");
        }
        LambdaQueryWrapper<Version> newVersionLambdaQueryWrapper = new LambdaQueryWrapper<>();
        newVersionLambdaQueryWrapper.eq(Version::getFromSoftId, version.getFromSoftId());
        newVersionLambdaQueryWrapper.eq(Version::getVer, version.getVer());
        Version newVersion = versionMapper.selectOne(newVersionLambdaQueryWrapper);

        msg.setFromSoftId(newVersion.getFromSoftId());
        msg.setFromVerId(newVersion.getId());
        msg.setStatus(1);
        msgMapper.insert(msg);
        redisUtil.set("version:" + version.getVkey(), version);
        redisUtil.set("id:version:" + version.getId(), version);
        return Result.ok("添加成功");
    }

    /**
     * 删除版本，会同步删除用户、数据、回复、日志
     *
     * @param versionC
     * @return
     */
    @Override
    public Result delVersion(Version versionC) {
        Version version = versionMapper.selectById(versionC.getId());
        if (CheckUtils.isObjectEmpty(version)) {
            return Result.error("删除失败，id错误");
        }
        //删除版本表
        versionMapper.deleteById(version);
        //删除版本安装包（记录 + 磁盘文件）
        versionFileService.deleteByVersionId(version.getId());
        //删除用户表
        LambdaQueryWrapper<User> userLambdaQueryWrapper = new LambdaQueryWrapper<>();
        userLambdaQueryWrapper.eq(User::getFromVerId, version.getId());
        userMapper.delete(userLambdaQueryWrapper);
        //删除数据表
        LambdaQueryWrapper<Data> dataLambdaQueryWrapper = new LambdaQueryWrapper<>();
        dataLambdaQueryWrapper.eq(Data::getFromVerId, version.getId());
        dataMapper.delete(dataLambdaQueryWrapper);
        //删除回复表
        LambdaQueryWrapper<Msg> msgLambdaQueryWrapper = new LambdaQueryWrapper<>();
        msgLambdaQueryWrapper.eq(Msg::getFromVerId, version.getId());
        msgMapper.delete(msgLambdaQueryWrapper);
        //删除日志表
        LambdaQueryWrapper<Plog> plogLambdaQueryWrapper = new LambdaQueryWrapper<>();
        plogLambdaQueryWrapper.eq(Plog::getFromVerId, version.getId());
        plogMapper.delete(plogLambdaQueryWrapper);

        redisUtil.del("version:" + version.getVkey());
        redisUtil.del("id:version:" + version.getId());
        return Result.ok("删除成功");
    }

    /**
     * 批量修改版本状态（启用/停用）
     * 同步更新数据库与 Redis 缓存，避免前端轮询期间读到旧状态
     *
     * @param ids    需要修改状态的版本 id 集合
     * @param status 目标状态，0=停用，1=正常
     * @return
     */
    @Override
    public Result batchUpdVersionStatus(List<Integer> ids, Integer status) {
        if (CheckUtils.isObjectEmpty(ids) || ids.isEmpty()) {
            return Result.error("请选择需要操作的版本");
        }
        if (CheckUtils.isObjectEmpty(status)) {
            return Result.error("状态参数不能为空");
        }
        if (status != 0 && status != 1) {
            return Result.error("状态参数错误");
        }
        int success = 0;
        int fail = 0;
        for (Integer id : ids) {
            // 仅更新 status 字段，避免覆盖其他字段
            Version update = new Version();
            update.setId(id);
            update.setStatus(status);
            int num = versionMapper.updateById(update);
            if (num > 0) {
                success++;
                // 同步刷新 Redis 缓存，确保更新立即生效
                Version newVersion = versionMapper.selectById(id);
                if (!CheckUtils.isObjectEmpty(newVersion)) {
                    redisUtil.set("version:" + newVersion.getVkey(), newVersion);
                    redisUtil.set("id:version:" + newVersion.getId(), newVersion);
                }
            } else {
                fail++;
            }
        }
        JSONObject retJson = new JSONObject(true);
        retJson.put("success", success);
        retJson.put("fail", fail);
        return Result.ok("批量操作完成", retJson);
    }

    /**
     * 获取版本列表_全部_简要
     *
     * @param versionC
     * @return
     */
    @Override
    public Result getVersionListEx(Version versionC) {
        LambdaQueryWrapper<Version> versionLambdaQueryWrapper = new LambdaQueryWrapper<>();
        versionLambdaQueryWrapper.eq(Version::getFromSoftId, versionC.getFromSoftId());
        versionLambdaQueryWrapper.select(Version::getId, Version::getVer, Version::getVkey);
        if (!CheckUtils.isObjectEmpty(versionC.getVer())) {
            versionLambdaQueryWrapper.like(Version::getVer, versionC.getVer());
        }
        List<Map<String, Object>> maps = versionMapper.selectMaps(versionLambdaQueryWrapper);
        return Result.ok("获取成功", maps);
    }

    /**
     * 获取更新日志
     *
     * @param skey
     * @return
     */
    @Override
    public Result getUpdateLog(String skey) {
        Soft soft = (Soft) redisUtil.get("soft:" + skey);
        if(CheckUtils.isObjectEmpty(soft)){
            return Result.error("skey错误");
        }
        LambdaQueryWrapper<Version> versionLambdaQueryWrapper = new LambdaQueryWrapper<>();
        versionLambdaQueryWrapper.eq(Version::getFromSoftId,soft.getId());
        versionLambdaQueryWrapper.orderBy(true,false,Version::getUpdTime);
        versionLambdaQueryWrapper.select(Version::getVer, Version::getUpdLog,Version::getUpdTime);
        List<Map<String, Object>> maps = versionMapper.selectMaps(versionLambdaQueryWrapper);
        JSONObject jsonObject = new JSONObject(true);
        jsonObject.put("softName",soft.getName());
        jsonObject.put("updlogList",maps);
        return Result.ok("获取成功",jsonObject);
    }
}

package cn.daenx.myauth.main.service.impl;

import cn.daenx.myauth.main.entity.*;
import cn.daenx.myauth.main.mapper.*;
import cn.daenx.myauth.util.CheckUtils;
import cn.daenx.myauth.util.MyUtils;
import cn.daenx.myauth.base.vo.MyPage;
import cn.daenx.myauth.base.vo.Result;
import cn.daenx.myauth.main.service.AdminSoftScopeService;
import cn.daenx.myauth.main.service.ISoftService;
import cn.daenx.myauth.main.service.VersionFileService;
import cn.daenx.myauth.util.RedisUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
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
public class SoftServiceImpl extends ServiceImpl<SoftMapper, Soft> implements ISoftService {
    @Resource
    private RedisUtil redisUtil;
    @Resource
    private SoftMapper softMapper;
    @Resource
    private VersionMapper versionMapper;
    @Resource
    private CardMapper cardMapper;
    @Resource
    private UserMapper userMapper;
    @Resource
    private EventMapper eventMapper;
    @Resource
    private DataMapper dataMapper;
    @Resource
    private BanMapper banMapper;
    @Resource
    private JsMapper jsMapper;
    @Resource
    private RoleMapper roleMapper;
    @Resource
    private MsgMapper msgMapper;
    @Resource
    private PlogMapper plogMapper;
    @Resource
    private VersionFileService versionFileService;
    @Resource
    private AdminSoftScopeService adminSoftScopeService;

    /**
     * 获取软件列表
     *
     * @param soft
     * @param myPage
     * @return
     */
    @Override
    public Result getSoftList(Soft soft, MyPage myPage) {
        Page<Soft> page = new Page<>(myPage.getPageIndex(), myPage.getPageSize(), true);
        if (!CheckUtils.isObjectEmpty(myPage.getOrders())) {
            for (int i = 0; i < myPage.getOrders().size(); i++) {
                myPage.getOrders().get(i).setColumn(MyUtils.camelToUnderline(myPage.getOrders().get(i).getColumn()));
            }
            page.setOrders(myPage.getOrders());
        }
        IPage<Soft> softPage = softMapper.selectPage(page, getQwSoft(soft));
        return Result.ok("获取成功", softPage);
    }

    @Override
    public Result getSoftList(Soft soft, MyPage myPage, Admin admin) {
        Page<Soft> page = new Page<>(myPage.getPageIndex(), myPage.getPageSize(), true);
        if (!CheckUtils.isObjectEmpty(myPage.getOrders())) {
            for (int i = 0; i < myPage.getOrders().size(); i++) {
                myPage.getOrders().get(i).setColumn(MyUtils.camelToUnderline(myPage.getOrders().get(i).getColumn()));
            }
            page.setOrders(myPage.getOrders());
        }
        LambdaQueryWrapper<Soft> wrapper = getQwSoft(soft);
        applySoftScope(wrapper, admin);
        IPage<Soft> softPage = softMapper.selectPage(page, wrapper);
        return Result.ok("获取成功", softPage);
    }

    private void applySoftScope(LambdaQueryWrapper<Soft> wrapper, Admin admin) {
        Set<Integer> allowed = adminSoftScopeService.resolve(admin);
        if (allowed == null) {
            return;
        }
        if (allowed.isEmpty()) {
            wrapper.eq(Soft::getId, -1);
        } else {
            wrapper.in(Soft::getId, allowed);
        }
    }

    /**
     * 添加软件
     *
     * @param soft
     * @return
     */
    @Override
    public Result addSoft(Soft soft) {
        soft.setAddTime(Integer.valueOf(MyUtils.getTimeStamp()));
        soft.setSkey(MyUtils.getUUID(true));
        if (soft.getDownloadAuth() == null) {
            soft.setDownloadAuth(0);
        }
        int num = softMapper.insert(soft);
        if (num <= 0) {
            return Result.error("添加失败");
        }
        redisUtil.set("soft:" + soft.getSkey(), soft);
        redisUtil.set("id:soft:" + soft.getId(), soft);
        return Result.ok("添加成功");
    }

    /**
     * 修改软件
     *
     * @param soft
     * @return
     */
    @Override
    public Result updSoft(Soft soft) {
        int num = softMapper.updateById(soft);
        if (num <= 0) {
            return Result.error("修改失败");
        }
        Soft newSoft = softMapper.selectById(soft.getId());
        redisUtil.set("soft:" + newSoft.getSkey(), newSoft);
        redisUtil.set("id:soft:" + newSoft.getId(), newSoft);
        return Result.ok("修改成功");
    }

    /**
     * 删除软件，会同步删除版本、卡密、用户、事件、数据、封禁、JS、回复、日志
     *
     * @param softC
     * @return
     */
    @Override
    public Result delSoft(Soft softC) {
        Soft soft = softMapper.selectById(softC.getId());
        if (CheckUtils.isObjectEmpty(soft)) {
            return Result.error("删除失败，id错误");
        }
        //删除软件表
        LambdaQueryWrapper<Soft> softLambdaQueryWrapper = new LambdaQueryWrapper<>();
        softLambdaQueryWrapper.eq(Soft::getId, soft.getId());
        softMapper.delete(softLambdaQueryWrapper);
        //删除版本表
        LambdaQueryWrapper<Version> versionLambdaQueryWrapper = new LambdaQueryWrapper<>();
        versionLambdaQueryWrapper.eq(Version::getFromSoftId, soft.getId());
        List<Version> versionList = versionMapper.selectList(versionLambdaQueryWrapper);
        for (Version version : versionList) {
            redisUtil.del("version:" + version.getVkey());
            redisUtil.del("id:version:" + version.getId());
        }
        versionMapper.delete(versionLambdaQueryWrapper);
        // 清理该软件所有版本的安装包（记录 + 磁盘文件）
        versionFileService.deleteBySoftId(soft.getId());
        //删除卡密表
        LambdaQueryWrapper<Card> cardLambdaQueryWrapper = new LambdaQueryWrapper<>();
        cardLambdaQueryWrapper.eq(Card::getFromSoftId, soft.getId());
        cardMapper.delete(cardLambdaQueryWrapper);
        //删除用户表
        LambdaQueryWrapper<User> userLambdaQueryWrapper = new LambdaQueryWrapper<>();
        userLambdaQueryWrapper.eq(User::getFromSoftId, soft.getId());
        List<User> userList = userMapper.selectList(userLambdaQueryWrapper);
        for (User user : userList) {
            //redisUtil.del("user:" + user.getFromSoftId() + ":" + user.getUser());
            Set<String> scan = redisUtil.scan("user:" + user.getFromSoftId() + ":" + user.getUser() + ":*");
            for (String s : scan) {
                redisUtil.del(s.toString());
            }
        }
        userMapper.delete(userLambdaQueryWrapper);
        //删除事件表
        LambdaQueryWrapper<Event> eventLambdaQueryWrapper = new LambdaQueryWrapper<>();
        eventLambdaQueryWrapper.eq(Event::getFromSoftId, soft.getId());
        eventMapper.delete(eventLambdaQueryWrapper);
        //删除数据表
        LambdaQueryWrapper<Data> dataLambdaQueryWrapper = new LambdaQueryWrapper<>();
        dataLambdaQueryWrapper.eq(Data::getFromSoftId, soft.getId());
        dataMapper.delete(dataLambdaQueryWrapper);
        //删除封禁表
        LambdaQueryWrapper<Ban> banLambdaQueryWrapper = new LambdaQueryWrapper<>();
        banLambdaQueryWrapper.eq(Ban::getFromSoftId, soft.getId());
        List<Ban> banList = banMapper.selectList(banLambdaQueryWrapper);
        for (Ban ban : banList) {
            redisUtil.del("ban:" + ban.getValue() + "-" + ban.getType() + "-" + ban.getFromSoftId());
        }
        banMapper.delete(banLambdaQueryWrapper);
        //删除JS表
        LambdaQueryWrapper<Js> jsLambdaQueryWrapper = new LambdaQueryWrapper<>();
        jsLambdaQueryWrapper.eq(Js::getFromSoftId, soft.getId());
        jsMapper.delete(jsLambdaQueryWrapper);
        //删除回复表
        LambdaQueryWrapper<Msg> msgLambdaQueryWrapper = new LambdaQueryWrapper<>();
        msgLambdaQueryWrapper.eq(Msg::getFromSoftId, soft.getId());
        msgMapper.delete(msgLambdaQueryWrapper);
        //删除角色表
        LambdaQueryWrapper<Role> roleLambdaQueryWrapper = new LambdaQueryWrapper<>();
        roleLambdaQueryWrapper.eq(Role::getFromSoftId, soft.getId());
        List<Role> roleList = roleMapper.selectList(roleLambdaQueryWrapper);
        for (Role role : roleList) {
            redisUtil.del("role:" + role.getId());
        }
        roleMapper.delete(roleLambdaQueryWrapper);
        //删除日志表
        LambdaQueryWrapper<Plog> plogLambdaQueryWrapper = new LambdaQueryWrapper<>();
        plogLambdaQueryWrapper.eq(Plog::getFromSoftId, soft.getId());
        plogMapper.delete(plogLambdaQueryWrapper);
        redisUtil.del("soft:" + soft.getSkey());
        redisUtil.del("id:soft:" + soft.getId());
        return Result.ok("删除成功");
    }

    /**
     * 获取软件，通过id或者skey
     *
     * @param soft
     * @return
     */
    @Override
    public Result getSoft(Soft soft) {
        LambdaQueryWrapper<Soft> softLambdaQueryWrapper = new LambdaQueryWrapper<>();
        softLambdaQueryWrapper.eq(!CheckUtils.isObjectEmpty(soft.getId()), Soft::getId, soft.getId());
        softLambdaQueryWrapper.eq(!CheckUtils.isObjectEmpty(soft.getSkey()), Soft::getSkey, soft.getSkey());
        Soft newSoft = softMapper.selectOne(softLambdaQueryWrapper);
        if (CheckUtils.isObjectEmpty(newSoft)) {
            return Result.error("查询失败，未找到");
        }
        return Result.ok("查询成功", newSoft);
    }


    /**
     * 获取查询条件构造器
     *
     * @param soft
     * @return
     */
    public LambdaQueryWrapper<Soft> getQwSoft(Soft soft) {
        LambdaQueryWrapper<Soft> LambdaQueryWrapper = new LambdaQueryWrapper<>();
        LambdaQueryWrapper.eq(!CheckUtils.isObjectEmpty(soft.getId()), Soft::getId, soft.getId());
        LambdaQueryWrapper.eq(!CheckUtils.isObjectEmpty(soft.getSkey()), Soft::getSkey, soft.getSkey());
        LambdaQueryWrapper.like(!CheckUtils.isObjectEmpty(soft.getName()), Soft::getName, soft.getName());
        LambdaQueryWrapper.eq(!CheckUtils.isObjectEmpty(soft.getStatus()), Soft::getStatus, soft.getStatus());
        LambdaQueryWrapper.eq(!CheckUtils.isObjectEmpty(soft.getType()), Soft::getType, soft.getType());
        LambdaQueryWrapper.like(!CheckUtils.isObjectEmpty(soft.getAddTime()), Soft::getAddTime, soft.getAddTime());
        LambdaQueryWrapper.eq(!CheckUtils.isObjectEmpty(soft.getGenKey()), Soft::getGenKey, soft.getGenKey());
        LambdaQueryWrapper.eq(!CheckUtils.isObjectEmpty(soft.getGenStatus()), Soft::getGenStatus, soft.getGenStatus());
        LambdaQueryWrapper.eq(!CheckUtils.isObjectEmpty(soft.getBindDeviceCode()), Soft::getBindDeviceCode, soft.getBindDeviceCode());
        LambdaQueryWrapper.eq(!CheckUtils.isObjectEmpty(soft.getHeartTime()), Soft::getHeartTime, soft.getHeartTime());
        LambdaQueryWrapper.eq(!CheckUtils.isObjectEmpty(soft.getRegister()), Soft::getRegister, soft.getRegister());
        LambdaQueryWrapper.eq(!CheckUtils.isObjectEmpty(soft.getSignTime()), Soft::getSignTime, soft.getSignTime());
        return LambdaQueryWrapper;
    }

    /**
     * 获取软件列表_全部_简要
     *
     * @param softC
     * @return
     */
    @Override
    public Result getSoftListEx(Soft softC) {
        LambdaQueryWrapper<Soft> softLambdaQueryWrapper = new LambdaQueryWrapper<>();
        softLambdaQueryWrapper.select(Soft::getId, Soft::getName, Soft::getSkey);
        if (!CheckUtils.isObjectEmpty(softC.getName())) {
            softLambdaQueryWrapper.like(Soft::getName, softC.getName());
        }
        List<Map<String, Object>> maps = softMapper.selectMaps(softLambdaQueryWrapper);
        return Result.ok("获取成功", maps);
    }

    @Override
    public Result getSoftListEx(Soft softC, Admin admin) {
        LambdaQueryWrapper<Soft> wrapper = new LambdaQueryWrapper<>();
        wrapper.select(Soft::getId, Soft::getName, Soft::getSkey);
        if (!CheckUtils.isObjectEmpty(softC.getName())) {
            wrapper.like(Soft::getName, softC.getName());
        }
        applySoftScope(wrapper, admin);
        List<Map<String, Object>> maps = softMapper.selectMaps(wrapper);
        return Result.ok("获取成功", maps);
    }

    /**
     * 获取软件列表_全部_简要_自助用
     *
     * @param name
     * @return
     */
    @Override
    public Result getSoftListSimple(String name) {
        LambdaQueryWrapper<Soft> softLambdaQueryWrapper = new LambdaQueryWrapper<>();
        softLambdaQueryWrapper.select(Soft::getName, Soft::getSkey);
        if (!CheckUtils.isObjectEmpty(name)) {
            softLambdaQueryWrapper.like(Soft::getName, name);
        }
        List<Map<String, Object>> maps = softMapper.selectMaps(softLambdaQueryWrapper);
        return Result.ok("获取成功", maps);
    }

    /**
     * 获取我的软件列表_简要
     * @param admin
     * @return
     */
    @Override
    public Result getMySoftListEx(Admin admin) {
        Set<Integer> allowed = adminSoftScopeService.resolve(admin);
        Collection<Object> list = new ArrayList<>();
        if (allowed == null) {
            // 超管角色且沿用历史范围时返回全部软件
            LambdaQueryWrapper<Soft> wrapper = new LambdaQueryWrapper<>();
            wrapper.select(Soft::getId, Soft::getName);
            for (Soft soft : softMapper.selectList(wrapper)) {
                Map<String, Object> map = new HashMap<>();
                map.put("id", soft.getId());
                map.put("name", soft.getName());
                list.add(map);
            }
            return Result.ok("获取成功", list);
        }
        for (Integer softId : allowed) {
            Soft obj = (Soft) redisUtil.get("id:soft:" + softId);
            if (obj == null) {
                obj = softMapper.selectById(softId);
            }
            if (obj == null) {
                continue;
            }
            Map<String, Object> map = new HashMap<>();
            map.put("id", softId);
            map.put("name", obj.getName());
            list.add(map);
        }
        return Result.ok("获取成功", list);
    }
}

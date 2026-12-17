package cn.daenx.myauth.main.service;

import cn.daenx.myauth.base.vo.Result;
import cn.daenx.myauth.main.entity.Soft;
import cn.daenx.myauth.main.entity.User;
import cn.daenx.myauth.util.CheckUtils;
import cn.daenx.myauth.util.RedisUtil;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 用户画像 / 软件统计聚合服务。
 *
 * 口径说明：
 * - 点数余额：ma_user.point 当前值；累计获得点数：ma_plog 中正数变动之和；累计消耗点数：负数变动绝对值之和。
 * - 在线时长：登录会话表按心跳增量累计；未主动离线的会话按 last_active_time 估算尾部时长（上限 1 小时）。
 * - 登录日期：会话 login_time 按自然日去重。
 */
@Slf4j
@Service
public class UserStatService {

    private static final int DAY_SECONDS = 24 * 60 * 60;
    private static final int QUERY_SESSION_CAP = 3600;

    @Resource
    private JdbcTemplate jdbcTemplate;
    @Resource
    private RedisUtil redisUtil;

    // ------------------------------------------------------------------
    // 采集：登录 / 心跳 / 离线
    // ------------------------------------------------------------------

    /** 登录成功时创建会话；同一 token 重复调用不会重复计数 */
    public void recordLogin(Soft soft, User user, String token) {
        try {
            if (soft == null || soft.getId() == null || user == null || token == null || token.isEmpty()) {
                return;
            }
            int now = nowSeconds();
            Integer userId = resolveUserId(soft.getId(), user);
            String sql = "INSERT IGNORE INTO ma_user_login_session " +
                    "(from_soft_id, from_user_id, user_name, token_hash, login_time, last_active_time, " +
                    "logout_time, online_seconds, ip, device_info, device_code, from_ver_id, end_reason) " +
                    "VALUES (?,?,?,?,?,?,NULL,0,?,?,?,?,'')";
            int inserted = jdbcTemplate.update(sql,
                    soft.getId(), userId, user.getUser(), tokenHash(token), now, now,
                    cut(user.getLastIp(), 64), cut(user.getDeviceInfo(), 255), cut(user.getDeviceCode(), 255),
                    user.getFromVerId());
            if (inserted > 0) {
                upsertDaily(soft.getId(), user.getUser(), now, 1, 0);
            }
        } catch (Exception e) {
            log.warn("记录登录会话失败: {}", e.getMessage());
        }
    }

    /** 心跳时把距上次心跳的时长累加到会话与当日统计 */
    public void recordHeart(Soft soft, User user, String token) {
        try {
            if (soft == null || soft.getId() == null || user == null || token == null || token.isEmpty()) {
                return;
            }
            int now = nowSeconds();
            Integer last;
            try {
                last = jdbcTemplate.queryForObject(
                        "SELECT last_active_time FROM ma_user_login_session " +
                                "WHERE from_soft_id=? AND token_hash=? AND logout_time IS NULL",
                        Integer.class, soft.getId(), tokenHash(token));
            } catch (EmptyResultDataAccessException e) {
                // 部署前已在线的会话没有历史记录，从当前时间开始补记
                recordLogin(soft, user, token);
                return;
            }
            int delta = Math.min(Math.max(now - (last == null ? now : last), 0), heartbeatCap(soft));
            if (delta <= 0) {
                return;
            }
            jdbcTemplate.update("UPDATE ma_user_login_session " +
                            "SET online_seconds=online_seconds+?, last_active_time=? " +
                            "WHERE from_soft_id=? AND token_hash=? AND logout_time IS NULL",
                    delta, now, soft.getId(), tokenHash(token));
            upsertDaily(soft.getId(), user.getUser(), now, 0, delta);
        } catch (Exception e) {
            log.warn("记录心跳在线时长失败: {}", e.getMessage());
        }
    }

    /** 主动离线：补齐最后一段时长并关闭会话 */
    public void recordOffline(Soft soft, User user, String token) {
        try {
            if (soft == null || soft.getId() == null || user == null || token == null || token.isEmpty()) {
                return;
            }
            int now = nowSeconds();
            Integer last;
            try {
                last = jdbcTemplate.queryForObject(
                        "SELECT last_active_time FROM ma_user_login_session " +
                                "WHERE from_soft_id=? AND token_hash=? AND logout_time IS NULL",
                        Integer.class, soft.getId(), tokenHash(token));
            } catch (EmptyResultDataAccessException e) {
                return;
            }
            int delta = Math.min(Math.max(now - (last == null ? now : last), 0), heartbeatCap(soft));
            jdbcTemplate.update("UPDATE ma_user_login_session " +
                            "SET online_seconds=online_seconds+?, last_active_time=?, logout_time=?, end_reason='logout' " +
                            "WHERE from_soft_id=? AND token_hash=? AND logout_time IS NULL",
                    delta, now, now, soft.getId(), tokenHash(token));
            if (delta > 0) {
                upsertDaily(soft.getId(), user.getUser(), now, 0, delta);
            }
        } catch (Exception e) {
            log.warn("记录离线时长失败: {}", e.getMessage());
        }
    }

    private void upsertDaily(Integer softId, String user, int now, int loginInc, long secondsInc) {
        String sql = "INSERT INTO ma_user_daily_stat " +
                "(stat_date, from_soft_id, user_name, login_count, online_seconds, last_active_time) " +
                "VALUES (FROM_UNIXTIME(?, '%Y-%m-%d'), ?, ?, ?, ?, ?) " +
                "ON DUPLICATE KEY UPDATE " +
                "login_count=login_count+VALUES(login_count), " +
                "online_seconds=online_seconds+VALUES(online_seconds), " +
                "last_active_time=GREATEST(last_active_time, VALUES(last_active_time))";
        jdbcTemplate.update(sql, now, softId, user, loginInc, secondsInc, now);
    }

    private Integer resolveUserId(Integer softId, User user) {
        if (user.getId() != null) {
            return user.getId();
        }
        if (text(user.getUser())) {
            try {
                return jdbcTemplate.queryForObject(
                        "SELECT id FROM ma_user WHERE from_soft_id=? AND user=? LIMIT 1",
                        Integer.class, softId, user.getUser());
            } catch (Exception ignored) {
                return null;
            }
        }
        return null;
    }

    private int heartbeatCap(Soft soft) {
        int base = soft.getHeartTime() == null ? 300 : soft.getHeartTime();
        return Math.min(Math.max(base * 2, 300), DAY_SECONDS);
    }

    // ------------------------------------------------------------------
    // 查询：总览 / 软件明细 / 用户画像 / 趋势
    // ------------------------------------------------------------------

    /** 顶部 KPI 总览 */
    public Result getOverview() {
        int now = nowSeconds();
        int todayStart = todayStartSeconds();
        int d1 = now - DAY_SECONDS;
        int d7 = now - 7 * DAY_SECONDS;
        int d30 = now - 30 * DAY_SECONDS;

        Map<String, Object> user = jdbcTemplate.queryForMap(
                "SELECT COUNT(*) AS c," +
                        "COALESCE(SUM(point),0) AS point_balance," +
                        "SUM(CASE WHEN auth_time=-1 OR (auth_time IS NOT NULL AND auth_time>=?) THEN 1 ELSE 0 END) AS auth_valid," +
                        "SUM(CASE WHEN auth_time=-1 THEN 1 ELSE 0 END) AS auth_permanent," +
                        "SUM(CASE WHEN auth_time IS NOT NULL AND auth_time>=0 AND auth_time<? THEN 1 ELSE 0 END) AS auth_expired," +
                        "SUM(CASE WHEN reg_time>=? THEN 1 ELSE 0 END) AS new_today," +
                        "SUM(CASE WHEN reg_time>=? THEN 1 ELSE 0 END) AS new_7d," +
                        "SUM(CASE WHEN last_time>=? THEN 1 ELSE 0 END) AS active_24h " +
                        "FROM ma_user", now, now, todayStart, d7, d1);

        Map<String, Object> point = jdbcTemplate.queryForMap(
                "SELECT COALESCE(SUM(CASE WHEN point>0 THEN point ELSE 0 END),0) AS point_in, " +
                        "COALESCE(SUM(CASE WHEN point<0 THEN -point ELSE 0 END),0) AS point_out FROM ma_plog");

        Map<String, Object> session = jdbcTemplate.queryForMap(
                "SELECT COUNT(*) AS login_count," +
                        "SUM(CASE WHEN login_time>=? THEN 1 ELSE 0 END) AS login_today," +
                        "SUM(CASE WHEN logout_time IS NULL THEN 1 ELSE 0 END) AS open_sessions," +
                        "COALESCE(SUM(online_seconds + CASE WHEN logout_time IS NULL " +
                        "THEN LEAST(?, GREATEST(0, ?-last_active_time)) ELSE 0 END),0) AS online_seconds " +
                        "FROM ma_user_login_session", todayStart, QUERY_SESSION_CAP, now);

        long todayOnline = longValue(jdbcTemplate.queryForObject(
                "SELECT COALESCE(SUM(online_seconds),0) FROM ma_user_daily_stat WHERE stat_date=CURDATE()", Long.class));
        long softCount = longValue(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM ma_soft", Long.class));

        JSONObject ret = new JSONObject(true);
        ret.put("softCount", softCount);
        ret.put("allCount", longValue(user.get("c")));
        ret.put("active24h", longValue(user.get("active_24h")));
        ret.put("authValid", longValue(user.get("auth_valid")));
        ret.put("authPermanent", longValue(user.get("auth_permanent")));
        ret.put("authExpired", longValue(user.get("auth_expired")));
        ret.put("newToday", longValue(user.get("new_today")));
        ret.put("new7d", longValue(user.get("new_7d")));
        ret.put("pointBalance", longValue(user.get("point_balance")));
        ret.put("pointIn", longValue(point.get("point_in")));
        ret.put("pointOut", longValue(point.get("point_out")));
        ret.put("loginCount", longValue(session.get("login_count")));
        ret.put("loginToday", longValue(session.get("login_today")));
        ret.put("openSessions", longValue(session.get("open_sessions")));
        ret.put("onlineSeconds", longValue(session.get("online_seconds")));
        ret.put("onlineSecondsToday", todayOnline);
        return Result.ok("获取成功", ret);
    }

    /** 每软件明细：一次查用户、点数、会话后合并，替代原来的逐软件 N+1 查询 */
    public Result getSoftStats() {
        int now = nowSeconds();
        int todayStart = todayStartSeconds();
        int d1 = now - DAY_SECONDS;
        int d7 = now - 7 * DAY_SECONDS;
        int d30 = now - 30 * DAY_SECONDS;

        List<Map<String, Object>> softs = jdbcTemplate.queryForList("SELECT id,name FROM ma_soft ORDER BY id DESC");
        Map<Integer, JSONObject> merged = new LinkedHashMap<>();
        for (Map<String, Object> soft : softs) {
            Integer id = intValue(soft.get("id"));
            JSONObject row = new JSONObject(true);
            row.put("id", id);
            row.put("softName", stringValue(soft.get("name")));
            row.put("onlineCount", onlineCount(id));
            merged.put(id, row);
        }

        List<Map<String, Object>> users = jdbcTemplate.queryForList(
                "SELECT from_soft_id, COUNT(*) AS all_count," +
                        "SUM(CASE WHEN reg_time>=? THEN 1 ELSE 0 END) AS new_today," +
                        "SUM(CASE WHEN reg_time>=? THEN 1 ELSE 0 END) AS new_7d," +
                        "SUM(CASE WHEN reg_time>=? THEN 1 ELSE 0 END) AS new_30d," +
                        "SUM(CASE WHEN last_time>=? THEN 1 ELSE 0 END) AS active_24h," +
                        "SUM(CASE WHEN auth_time=-1 OR (auth_time IS NOT NULL AND auth_time>=?) THEN 1 ELSE 0 END) AS auth_valid," +
                        "SUM(CASE WHEN auth_time=-1 THEN 1 ELSE 0 END) AS auth_permanent," +
                        "SUM(CASE WHEN auth_time IS NOT NULL AND auth_time>=0 AND auth_time<? THEN 1 ELSE 0 END) AS auth_expired," +
                        "COALESCE(SUM(point),0) AS point_balance " +
                        "FROM ma_user GROUP BY from_soft_id",
                todayStart, d7, d30, d1, now, now);
        mergeGroup(merged, users, "all_count", "allCount");
        mergeGroup(merged, users, "new_today", "nearly1");
        mergeGroup(merged, users, "new_7d", "nearly7");
        mergeGroup(merged, users, "new_30d", "nearly30");
        mergeGroup(merged, users, "active_24h", "active24h");
        mergeGroup(merged, users, "auth_valid", "authValid");
        mergeGroup(merged, users, "auth_permanent", "authPermanent");
        mergeGroup(merged, users, "auth_expired", "authExpired");
        mergeGroup(merged, users, "point_balance", "pointBalance");

        List<Map<String, Object>> points = jdbcTemplate.queryForList(
                "SELECT u.from_soft_id," +
                        "COALESCE(SUM(CASE WHEN p.point>0 THEN p.point ELSE 0 END),0) AS point_in," +
                        "COALESCE(SUM(CASE WHEN p.point<0 THEN -p.point ELSE 0 END),0) AS point_out " +
                        "FROM ma_plog p JOIN ma_user u ON u.from_soft_id=p.from_soft_id AND u.user=p.from_user " +
                        "GROUP BY u.from_soft_id");
        mergeGroup(merged, points, "point_in", "pointIn");
        mergeGroup(merged, points, "point_out", "pointOut");

        List<Map<String, Object>> sessions = jdbcTemplate.queryForList(
                "SELECT from_soft_id, COUNT(*) AS login_count," +
                        "SUM(CASE WHEN login_time>=? THEN 1 ELSE 0 END) AS login_today," +
                        "COALESCE(SUM(online_seconds + CASE WHEN logout_time IS NULL " +
                        "THEN LEAST(?, GREATEST(0, ?-last_active_time)) ELSE 0 END),0) AS online_seconds " +
                        "FROM ma_user_login_session GROUP BY from_soft_id",
                todayStart, QUERY_SESSION_CAP, now);
        mergeGroup(merged, sessions, "login_count", "loginCount");
        mergeGroup(merged, sessions, "login_today", "loginToday");
        mergeGroup(merged, sessions, "online_seconds", "onlineSeconds");

        JSONArray array = new JSONArray();
        for (Map.Entry<Integer, JSONObject> entry : merged.entrySet()) {
            JSONObject row = entry.getValue();
            fillDefaults(row,
                    "allCount", "nearly1", "nearly7", "nearly30", "active24h",
                    "authValid", "authPermanent", "authExpired",
                    "pointBalance", "pointIn", "pointOut",
                    "loginCount", "loginToday", "onlineSeconds");
            array.add(row);
        }
        JSONObject ret = new JSONObject(true);
        ret.put("list", array);
        ret.put("total", array.size());
        return Result.ok("获取成功", ret);
    }

    /** 用户画像分页 */
    public Result getUserProfileList(JSONObject params) {
        int pageIndex = Math.max(params.getIntValue("pageIndex") == 0 ? 1 : params.getIntValue("pageIndex"), 1);
        int pageSize = params.getIntValue("pageSize") == 0 ? 20 : params.getIntValue("pageSize");
        pageSize = Math.min(Math.max(pageSize, 1), 100);
        int now = nowSeconds();
        Integer softId = params.getInteger("softId");

        List<Object> joinArgs = new ArrayList<>();
        StringBuilder sessionJoin = new StringBuilder(
                " LEFT JOIN (SELECT s.from_soft_id, s.user_name, COUNT(*) AS login_count," +
                        "COUNT(DISTINCT DATE(FROM_UNIXTIME(s.login_time))) AS login_days," +
                        "COALESCE(SUM(s.online_seconds + CASE WHEN s.logout_time IS NULL " +
                        "THEN LEAST(?, GREATEST(0, ?-s.last_active_time)) ELSE 0 END),0) AS online_seconds," +
                        "MIN(s.login_time) AS first_login_time, MAX(s.login_time) AS last_session_time " +
                        "FROM ma_user_login_session s ");
        joinArgs.add(QUERY_SESSION_CAP);
        joinArgs.add(now);
        if (softId != null) {
            sessionJoin.append("WHERE s.from_soft_id=? ");
            joinArgs.add(softId);
        }
        sessionJoin.append("GROUP BY s.from_soft_id, s.user_name) ss " +
                "ON ss.from_soft_id=u.from_soft_id AND ss.user_name=u.user ");

        String pointJoin = " LEFT JOIN (SELECT p.from_soft_id, p.from_user," +
                "COALESCE(SUM(CASE WHEN p.point>0 THEN p.point ELSE 0 END),0) AS point_in," +
                "COALESCE(SUM(CASE WHEN p.point<0 THEN -p.point ELSE 0 END),0) AS point_out " +
                "FROM ma_plog p GROUP BY p.from_soft_id, p.from_user) pp " +
                "ON pp.from_soft_id=u.from_soft_id AND pp.from_user=u.user ";

        List<Object> whereArgs = new ArrayList<>();
        StringBuilder where = new StringBuilder(" WHERE 1=1 ");
        if (softId != null) {
            where.append("AND u.from_soft_id=? ");
            whereArgs.add(softId);
        }
        String keyword = params.getString("keyword");
        if (text(keyword)) {
            where.append("AND (u.user LIKE ? OR u.name LIKE ? OR u.qq LIKE ? OR u.device_code LIKE ? OR u.last_ip LIKE ?) ");
            String like = "%" + keyword + "%";
            for (int i = 0; i < 5; i++) {
                whereArgs.add(like);
            }
        }
        String authStatus = params.getString("authStatus");
        if ("permanent".equals(authStatus)) {
            where.append("AND u.auth_time=-1 ");
        } else if ("valid".equals(authStatus)) {
            where.append("AND (u.auth_time=-1 OR (u.auth_time IS NOT NULL AND u.auth_time>=?)) ");
            whereArgs.add(now);
        } else if ("expired".equals(authStatus)) {
            where.append("AND u.auth_time IS NOT NULL AND u.auth_time>=0 AND u.auth_time<? ");
            whereArgs.add(now);
        }
        Integer activeFrom = params.getInteger("activeFrom");
        Integer activeTo = params.getInteger("activeTo");
        if (activeFrom != null) {
            where.append("AND u.last_time>=? ");
            whereArgs.add(activeFrom);
        }
        if (activeTo != null) {
            where.append("AND u.last_time<? ");
            whereArgs.add(activeTo);
        }

        String select = "SELECT u.id, u.user, u.name, u.qq, u.point AS point_balance, u.reg_time, u.last_time," +
                "u.auth_time, u.last_ip, u.device_info, u.device_code, u.from_soft_id, u.from_ver_id, u.ckey," +
                "sf.name AS soft_name, COALESCE(pp.point_in,0) AS point_in, COALESCE(pp.point_out,0) AS point_out," +
                "COALESCE(ss.login_count,0) AS login_count, COALESCE(ss.login_days,0) AS login_days," +
                "COALESCE(ss.online_seconds,0) AS online_seconds," +
                "ss.first_login_time, ss.last_session_time " +
                "FROM ma_user u LEFT JOIN ma_soft sf ON sf.id=u.from_soft_id " + pointJoin + sessionJoin;
        String from = "FROM ma_user u " + pointJoin + sessionJoin;

        List<Object> countArgs = new ArrayList<>(joinArgs);
        countArgs.addAll(whereArgs);
        long total = longValue(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) " + from + where, Long.class, countArgs.toArray()));

        Map<String, String> sortMap = new HashMap<>();
        sortMap.put("lastTime", "u.last_time");
        sortMap.put("regTime", "u.reg_time");
        sortMap.put("point", "u.point");
        sortMap.put("pointIn", "point_in");
        sortMap.put("onlineSeconds", "online_seconds");
        sortMap.put("loginCount", "login_count");
        sortMap.put("loginDays", "login_days");
        sortMap.put("userName", "u.user");
        String orderBy = sortMap.getOrDefault(params.getString("sortField"), "u.last_time");
        String order = "asc".equalsIgnoreCase(params.getString("sortOrder")) ? "ASC" : "DESC";

        List<Object> queryArgs = new ArrayList<>(joinArgs);
        queryArgs.addAll(whereArgs);
        queryArgs.add((pageIndex - 1) * pageSize);
        queryArgs.add(pageSize);
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                select + where + "ORDER BY " + orderBy + " " + order + ", u.id DESC LIMIT ?,?",
                queryArgs.toArray());

        JSONArray array = new JSONArray();
        for (Map<String, Object> row : rows) {
            JSONObject item = new JSONObject(true);
            for (Map.Entry<String, Object> entry : row.entrySet()) {
                item.put(entry.getKey(), entry.getValue());
            }
            item.put("authStatus", authStatusLabel(intValue(row.get("auth_time")), now));
            array.add(item);
        }
        JSONObject ret = new JSONObject(true);
        ret.put("list", array);
        ret.put("total", total);
        ret.put("pageIndex", pageIndex);
        ret.put("pageSize", pageSize);
        ret.put("pageNum", (int) Math.ceil((double) total / pageSize));
        return Result.ok("获取成功", ret);
    }

    /** 单用户画像详情：基本信息 + 最近会话 + 最近点数流水 */
    public Result getUserProfileDetail(Integer userId) {
        if (userId == null) {
            return Result.error("参数错误");
        }
        int now = nowSeconds();
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT u.id, u.user, u.name, u.qq, u.point AS point_balance, u.reg_time, u.last_time," +
                        "u.auth_time, u.last_ip, u.device_info, u.device_code, u.from_soft_id, u.from_ver_id, u.ckey," +
                        "sf.name AS soft_name " +
                        "FROM ma_user u LEFT JOIN ma_soft sf ON sf.id=u.from_soft_id WHERE u.id=?", userId);
        if (rows.isEmpty()) {
            return Result.error("未找到用户");
        }
        JSONObject userJson = new JSONObject(true);
        for (Map.Entry<String, Object> entry : rows.get(0).entrySet()) {
            userJson.put(entry.getKey(), entry.getValue());
        }
        userJson.put("authStatus", authStatusLabel(intValue(rows.get(0).get("auth_time")), now));

        List<Map<String, Object>> sessions = jdbcTemplate.queryForList(
                "SELECT login_time, last_active_time, logout_time," +
                        "(online_seconds + CASE WHEN logout_time IS NULL " +
                        "THEN LEAST(?, GREATEST(0, ?-last_active_time)) ELSE 0 END) AS online_seconds," +
                        "ip, device_info, device_code " +
                        "FROM ma_user_login_session WHERE from_soft_id=? AND user_name=? " +
                        "ORDER BY login_time DESC LIMIT 50",
                QUERY_SESSION_CAP, now, rows.get(0).get("from_soft_id"), rows.get(0).get("user"));
        List<Map<String, Object>> points = jdbcTemplate.queryForList(
                "SELECT add_time, point, after_point, from_event_name, remark FROM ma_plog " +
                        "WHERE from_soft_id=? AND from_user=? ORDER BY add_time DESC, id DESC LIMIT 50",
                rows.get(0).get("from_soft_id"), rows.get(0).get("user"));

        JSONObject ret = new JSONObject(true);
        ret.put("user", userJson);
        ret.put("sessions", sessions);
        ret.put("points", points);
        return Result.ok("获取成功", ret);
    }

    /** 趋势：每日新增、活跃登录、获得点数、在线时长 */
    public Result getTrend(JSONObject params) {
        int days = params.getIntValue("days");
        if (days <= 0) {
            days = 7;
        }
        days = Math.min(days, 30);
        Integer softId = params.getInteger("softId");
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        long todayStart = cal.getTimeInMillis() / 1000L;
        long start = todayStart - (long) (days - 1) * DAY_SECONDS;

        List<Object> userArgs = new ArrayList<>();
        userArgs.add(start);
        StringBuilder userSql = new StringBuilder("SELECT UNIX_TIMESTAMP(DATE(FROM_UNIXTIME(reg_time))) AS d, COUNT(*) AS c FROM ma_user WHERE reg_time>=? ");
        if (softId != null) {
            userSql.append("AND from_soft_id=? ");
            userArgs.add(softId);
        }
        userSql.append("GROUP BY d");
        Map<Long, Long> newUsers = dayMap(jdbcTemplate.queryForList(userSql.toString(), userArgs.toArray()), "c");

        List<Object> dailyArgs = new ArrayList<>();
        dailyArgs.add(new java.sql.Date(start * 1000L));
        StringBuilder dailySql = new StringBuilder("SELECT UNIX_TIMESTAMP(stat_date) AS d, SUM(login_count) AS c, " +
                "COALESCE(SUM(online_seconds),0) AS s FROM ma_user_daily_stat WHERE stat_date>=? ");
        if (softId != null) {
            dailySql.append("AND from_soft_id=? ");
            dailyArgs.add(softId);
        }
        dailySql.append("GROUP BY stat_date");
        List<Map<String, Object>> dailyRows = jdbcTemplate.queryForList(dailySql.toString(), dailyArgs.toArray());
        Map<Long, Long> loginCounts = dayMap(dailyRows, "c");
        Map<Long, Long> onlineSeconds = dayMap(dailyRows, "s");

        List<Object> pointArgs = new ArrayList<>();
        pointArgs.add(start);
        StringBuilder pointSql = new StringBuilder("SELECT UNIX_TIMESTAMP(DATE(FROM_UNIXTIME(p.add_time))) AS d, " +
                "COALESCE(SUM(CASE WHEN p.point>0 THEN p.point ELSE 0 END),0) AS c " +
                "FROM ma_plog p JOIN ma_user u ON u.from_soft_id=p.from_soft_id AND u.user=p.from_user " +
                "WHERE p.add_time>=? ");
        if (softId != null) {
            pointSql.append("AND u.from_soft_id=? ");
            pointArgs.add(softId);
        }
        pointSql.append("GROUP BY d");
        Map<Long, Long> pointsIn = dayMap(jdbcTemplate.queryForList(pointSql.toString(), pointArgs.toArray()), "c");

        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");
        JSONArray array = new JSONArray();
        for (int i = 0; i < days; i++) {
            long day = todayStart - (long) (days - 1 - i) * DAY_SECONDS;
            JSONObject row = new JSONObject(true);
            row.put("date", sdf.format(new Date(day * 1000L)));
            row.put("newUsers", newUsers.getOrDefault(day, 0L));
            row.put("loginCount", loginCounts.getOrDefault(day, 0L));
            row.put("pointIn", pointsIn.getOrDefault(day, 0L));
            row.put("onlineSeconds", onlineSeconds.getOrDefault(day, 0L));
            array.add(row);
        }
        JSONObject ret = new JSONObject(true);
        ret.put("list", array);
        return Result.ok("获取成功", ret);
    }

    // ------------------------------------------------------------------
    // 工具方法
    // ------------------------------------------------------------------

    private int onlineCount(Integer softId) {
        Set<String> scan = redisUtil.scan("user:" + softId + ":*");
        return scan == null ? 0 : scan.size();
    }

    private void mergeGroup(Map<Integer, JSONObject> merged, List<Map<String, Object>> rows,
                            String sourceKey, String targetKey) {
        for (Map<String, Object> row : rows) {
            Integer softId = intValue(row.get("from_soft_id"));
            JSONObject target = merged.get(softId);
            if (target != null) {
                target.put(targetKey, longValue(row.get(sourceKey)));
            }
        }
    }

    private void fillDefaults(JSONObject row, String... keys) {
        for (String key : keys) {
            if (row.get(key) == null) {
                row.put(key, 0L);
            }
        }
    }

    private Map<Long, Long> dayMap(List<Map<String, Object>> rows, String valueKey) {
        Map<Long, Long> map = new HashMap<>();
        for (Map<String, Object> row : rows) {
            map.put(longValue(row.get("d")), longValue(row.get(valueKey)));
        }
        return map;
    }

    private String authStatusLabel(Integer authTime, int now) {
        if (authTime == null) {
            return "无授权";
        }
        if (authTime == -1) {
            return "永久授权";
        }
        return authTime >= now ? "有效授权" : "已过期";
    }

    private String tokenHash(String token) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(token.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) {
                sb.append(String.format("%02x", b & 0xff));
            }
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(token.hashCode());
        }
    }

    private String cut(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }

    private boolean text(String value) {
        return value != null && !value.trim().isEmpty();
    }

    private int nowSeconds() {
        return (int) (System.currentTimeMillis() / 1000L);
    }

    private int todayStartSeconds() {
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return (int) (cal.getTimeInMillis() / 1000L);
    }

    private long longValue(Object value) {
        if (value == null) {
            return 0L;
        }
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        try {
            return Long.parseLong(value.toString());
        } catch (Exception e) {
            return 0L;
        }
    }

    private Integer intValue(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        try {
            return Integer.parseInt(value.toString());
        } catch (Exception e) {
            return null;
        }
    }

    private String stringValue(Object value) {
        return value == null ? "" : value.toString();
    }
}

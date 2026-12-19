package cn.daenx.myauth.main.service;

import cn.daenx.myauth.base.vo.Result;
import cn.daenx.myauth.main.entity.Soft;
import cn.daenx.myauth.main.entity.User;
import cn.daenx.myauth.util.IpUtil;
import com.alibaba.fastjson.JSONObject;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 下载鉴权与流式输出服务。
 *
 * 安全模型：
 * - 软件级配置 ma_soft.download_auth：0=公开下载；1=需该软件的终端用户登录后下载；
 * - 需登录时，下载链接必须带有效 ticket（浏览器下载页登录 / SDK 已登录用户申请），
 *   ticket 绑定软件ID + 用户账号 + 有效期，由 DownloadTicketService 无状态校验；
 * - 公开/登录两种模式统一走后端流式输出，支持 Range 断点续传，并在「从 0 字节开始下载」时计数，
 *   Range 续传请求不重复计数。
 *
 * @author Shell
 */
@Slf4j
@Service
public class DownloadService {

    @Resource
    private JdbcTemplate jdbcTemplate;
    @Resource
    private VersionFileService versionFileService;
    @Resource
    private DownloadTicketService ticketService;
    @Resource
    private DownloadSettingsService downloadSettings;

    /** 公开下载页：软件与版本列表 */
    public Result listSoftwares(String skey) {
        return Result.ok("获取成功", versionFileService.listPublicPackages(skey == null ? null : skey.trim()));
    }

    /**
     * 公开下载页登录：校验该软件的终端用户账号/密码（或卡密）、授权到期与封禁状态，
     * 通过后签发下载票据（同一软件下所有版本安装包通用，有效期内有效）。
     */
    public Result loginForWeb(Map<String, String> body) {
        String skey = trim(body == null ? null : body.get("skey"));
        String user = trim(body == null ? null : body.get("user"));
        String pass = body == null || body.get("pass") == null ? "" : body.get("pass");
        String ckey = body == null || body.get("ckey") == null ? "" : body.get("ckey");
        if (skey.isEmpty()) {
            return Result.error("skey不能为空");
        }
        if (user.isEmpty()) {
            return Result.error("账号不能为空");
        }
        if (pass.isEmpty() && ckey.isEmpty()) {
            return Result.error("密码和卡密不能都为空");
        }
        List<Map<String, Object>> softRows = jdbcTemplate.queryForList(
                "SELECT id, skey, name, status, COALESCE(download_auth, 0) AS download_auth " +
                        "FROM ma_soft WHERE skey = ?", skey);
        if (softRows.isEmpty()) {
            return Result.error("skey错误");
        }
        Map<String, Object> softRow = softRows.get(0);
        int softId = ((Number) softRow.get("id")).intValue();
        int softStatus = softRow.get("status") == null ? 0 : ((Number) softRow.get("status")).intValue();
        int downloadAuth = softRow.get("download_auth") == null ? 0 : ((Number) softRow.get("download_auth")).intValue();
        if (softStatus == 0) {
            return Result.error("软件已停用");
        }
        if (softStatus == 2) {
            return Result.error("软件维护中");
        }
        if (downloadAuth != 1) {
            return Result.error("该软件无需登录，可直接下载");
        }

        List<Map<String, Object>> userRows = jdbcTemplate.queryForList(
                "SELECT id, user, pass, ckey, auth_time FROM ma_user WHERE user = ? AND from_soft_id = ?",
                user, softId);
        if (userRows.isEmpty()) {
            return Result.error("账号不存在");
        }
        Map<String, Object> userRow = userRows.get(0);
        String dbPass = str(userRow.get("pass"));
        String dbCkey = str(userRow.get("ckey"));
        // 与客户端登录逻辑保持一致：账号本身无密码无卡密（免费模式常见）时允许直接登录
        if (!(dbPass.isEmpty() && dbCkey.isEmpty())) {
            if (!pass.isEmpty() && !pass.equals(dbPass)) {
                return Result.error("密码错误");
            }
            if (!ckey.isEmpty() && !ckey.equals(dbCkey)) {
                return Result.error("卡密错误");
            }
        }
        int now = (int) (System.currentTimeMillis() / 1000L);
        Object authObj = userRow.get("auth_time");
        if (authObj != null) {
            int authTime = ((Number) authObj).intValue();
            if (authTime != -1 && authTime < now) {
                return Result.error("授权已到期");
            }
        }
        Integer banCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM ma_ban WHERE value = ? AND type = 3 AND from_soft_id IN (0, ?) " +
                        "AND (to_time = -1 OR to_time > ?)", Integer.class, user, softId, now);
        if (banCount != null && banCount > 0) {
            return Result.error("账号已被封禁");
        }

        DownloadTicketService.Issued issued = ticketService.issue(softId, user);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("ticket", issued.ticket);
        result.put("user", user);
        result.put("expireTime", issued.expireTime);
        result.put("expireIn", downloadSettings.getTicketTtlSeconds());
        return Result.ok("登录成功", result);
    }

    /**
     * SDK：已登录的软件用户获取安装包下载链接（按 ver 指定版本，缺省取有安装包的最新启用版本）。
     * 需登录下载的软件此处签发带 ticket 的临时链接，客户端可直接下载。
     */
    public Result getDownloadUrlForUser(Soft soft, User user, String ver) {
        if (soft == null || user == null) {
            return Result.error("参数错误");
        }
        String targetVer = ver == null ? "" : ver.trim();
        Map<String, Object> row = versionFileService.findDownloadRowByVersion(soft.getId(), targetVer);
        if (row == null) {
            return Result.error("该软件暂无可用安装包");
        }
        int softStatus = row.get("soft_status") == null ? 0 : ((Number) row.get("soft_status")).intValue();
        if (softStatus == 0) {
            return Result.error("软件已停用");
        }
        String storedName = str(row.get("stored_name"));
        boolean needLogin = row.get("soft_download_auth") != null
                && ((Number) row.get("soft_download_auth")).intValue() == 1;
        String baseUrl = versionFileService.buildUrl(storedName);
        JSONObject ret = new JSONObject(true);
        ret.put("ver", str(row.get("ver")));
        ret.put("fileName", str(row.get("orig_name")));
        ret.put("fileSize", ((Number) row.get("file_size")).longValue());
        ret.put("fileSha256", str(row.get("sha256")));
        ret.put("needLogin", needLogin);
        if (needLogin) {
            DownloadTicketService.Issued issued = ticketService.issue(soft.getId(), user.getUser());
            ret.put("ticket", issued.ticket);
            ret.put("expireTime", issued.expireTime);
            ret.put("downloadUrl", baseUrl + "?ticket=" + URLEncoder.encode(issued.ticket, StandardCharsets.UTF_8));
        } else {
            ret.put("ticket", "");
            ret.put("expireTime", 0L);
            ret.put("downloadUrl", baseUrl);
        }
        ret.put("downloadPageUrl", versionFileService.buildPageUrl(str(row.get("skey"))));
        return Result.ok("获取成功", ret);
    }

    /**
     * 流式输出安装包（支持 Range）。鉴权、计数、文件读取都在此完成。
     */
    public void serveFile(String storedName, String ticket, HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        if (storedName == null || storedName.isEmpty() || storedName.contains("/") || storedName.contains("\\")
                || storedName.contains("..")) {
            writeJson(response, 400, Result.error(400, "参数错误").toJsonString());
            return;
        }
        Map<String, Object> row = versionFileService.findDownloadRow(storedName);
        if (row == null) {
            writeJson(response, 404, Result.error(404, "文件不存在").toJsonString());
            return;
        }
        int softId = ((Number) row.get("from_soft_id")).intValue();
        int versionId = ((Number) row.get("from_version_id")).intValue();
        int softStatus = row.get("soft_status") == null ? 0 : ((Number) row.get("soft_status")).intValue();
        int versionStatus = row.get("version_status") == null ? 0 : ((Number) row.get("version_status")).intValue();
        String versionStoredName = str(row.get("stored_name"));
        if (softStatus == 0) {
            writeJson(response, 403, Result.error(403, "软件已停用").toJsonString());
            return;
        }
        if (softStatus == 2) {
            writeJson(response, 503, Result.error(503, "软件维护中").toJsonString());
            return;
        }
        if (versionStatus == 0) {
            writeJson(response, 403, Result.error(403, "该版本已停用").toJsonString());
            return;
        }

        boolean needLogin = row.get("soft_download_auth") != null
                && ((Number) row.get("soft_download_auth")).intValue() == 1;
        String userAccount = "";
        if (needLogin) {
            DownloadTicketService.Ticket t = ticketService.verify(ticket);
            if (t == null || t.softId != softId) {
                JSONObject ret = new JSONObject(true);
                ret.put("code", 401);
                ret.put("success", false);
                ret.put("msg", "该软件下载需要登录验证，请前往下载页登录后再下载");
                JSONObject data = new JSONObject(true);
                data.put("needLogin", true);
                data.put("loginUrl", versionFileService.buildPageUrl(str(row.get("skey"))));
                ret.put("result", data);
                ret.put("timestamp", System.currentTimeMillis());
                writeJson(response, 401, ret.toJSONString());
                return;
            }
            userAccount = t.user == null ? "" : t.user;
        }

        Path path;
        try {
            path = versionFileService.resolveStoredPath(versionStoredName);
        } catch (IllegalArgumentException e) {
            writeJson(response, 400, Result.error(400, "参数错误").toJsonString());
            return;
        }
        if (!Files.exists(path) || !Files.isRegularFile(path)) {
            writeJson(response, 404, Result.error(404, "文件不存在").toJsonString());
            return;
        }
        long size = Files.size(path);
        String rangeHeader = request.getHeader(HttpHeaders.RANGE);
        long start = 0;
        long end = size - 1;
        boolean partial = false;
        if (rangeHeader != null && !rangeHeader.trim().isEmpty()) {
            long[] range = parseRange(rangeHeader, size);
            if (range == null) {
                response.setHeader(HttpHeaders.CONTENT_RANGE, "bytes */" + size);
                writeJson(response, 416, Result.error(416, "Range不合法").toJsonString());
                return;
            }
            start = range[0];
            end = range[1];
            partial = true;
        }
        boolean head = "HEAD".equalsIgnoreCase(request.getMethod());
        // 计数口径：GET 且从文件开头开始传输（完整下载，或 Range 起点为 0）；续传请求不重复计数
        if (!head && (!partial || start == 0)) {
            versionFileService.recordDownload(softId, versionId, versionStoredName, userAccount,
                    IpUtil.getIpAddr(request));
        }

        long length = Math.max(0, end - start + 1);
        response.setStatus(partial ? HttpServletResponse.SC_PARTIAL_CONTENT : HttpServletResponse.SC_OK);
        // 同版本重复上传会替换内容，禁止浏览器/CDN 缓存旧包
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        response.setContentType("application/octet-stream");
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION,
                org.springframework.http.ContentDisposition.attachment()
                        .filename(str(row.get("orig_name")), StandardCharsets.UTF_8).build().toString());
        response.setHeader(HttpHeaders.ACCEPT_RANGES, "bytes");
        response.setHeader(HttpHeaders.CONTENT_LENGTH, String.valueOf(length));
        if (partial) {
            response.setHeader(HttpHeaders.CONTENT_RANGE, "bytes " + start + "-" + end + "/" + size);
        }
        if (head || size <= 0) {
            return;
        }
        try (RandomAccessFile raf = new RandomAccessFile(path.toFile(), "r");
             OutputStream out = response.getOutputStream()) {
            raf.seek(start);
            byte[] buf = new byte[64 * 1024];
            long remaining = length;
            while (remaining > 0) {
                int n = raf.read(buf, 0, (int) Math.min(buf.length, remaining));
                if (n == -1) {
                    break;
                }
                out.write(buf, 0, n);
                remaining -= n;
            }
            out.flush();
        } catch (IOException e) {
            // 客户端主动取消/暂停/断线属于正常现象，只记简短日志，不打印堆栈
            log.info("下载中断: storedName={}, msg={}", storedName, e.getMessage());
        }
    }

    /**
     * 解析单段 Range 头，返回 {start, end}；非法返回 null。
     */
    private static long[] parseRange(String header, long size) {
        String h = header.trim();
        if (!h.startsWith("bytes=") || size <= 0) {
            return null;
        }
        String spec = h.substring(6).trim();
        int comma = spec.indexOf(',');
        if (comma >= 0) {
            spec = spec.substring(0, comma).trim();
        }
        int dash = spec.indexOf('-');
        if (dash < 0) {
            return null;
        }
        String a = spec.substring(0, dash).trim();
        String b = spec.substring(dash + 1).trim();
        try {
            long start;
            long end;
            if (a.isEmpty()) {
                long suffix = Long.parseLong(b);
                if (suffix <= 0) {
                    return null;
                }
                start = Math.max(0, size - suffix);
                end = size - 1;
            } else {
                start = Long.parseLong(a);
                end = b.isEmpty() ? size - 1 : Long.parseLong(b);
            }
            if (start < 0 || start >= size) {
                return null;
            }
            if (end >= size) {
                end = size - 1;
            }
            if (end < start) {
                return null;
            }
            return new long[]{start, end};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static void writeJson(HttpServletResponse response, int status, String json) throws IOException {
        response.setStatus(status);
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        response.setCharacterEncoding("UTF-8");
        response.setContentType("application/json; charset=UTF-8");
        response.getWriter().write(json);
        response.getWriter().flush();
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }
}

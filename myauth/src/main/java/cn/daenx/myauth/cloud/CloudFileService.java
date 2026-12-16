package cn.daenx.myauth.cloud;

import cn.daenx.myauth.util.IpUtil;
import cn.daenx.myauth.util.RedisUtil;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 配置云文件、共享空间、授权、分享链接与下载流的统一服务。
 *
 * 权限模型：
 * - 个人文件：仅上传者本人可见/可用；
 * - 共享空间：创建者拥有全部权限，其他用户需显式授权（位：1=下载，2=上传）；
 * - 分享链接：链接本身即凭证，可设过期时间与最大下载次数，需下载审核时由管理员放行；
 * - 审核中的文件：仅上传者可查看，其他用户与分享链接均不可用。
 *
 * @author Shell
 */
@Slf4j
@Service
public class CloudFileService {

    private static final String FILE_SELECT =
            "SELECT f.id, f.from_soft_id, f.space_id, f.owner_user, f.orig_name, f.stored_name, f.file_size, " +
                    "f.sha256, f.content_type, f.description, f.category, f.is_public, f.title, f.meta_json, " +
                    "f.audit_status, f.audit_remark, f.status, f.add_time, " +
                    "s.name AS space_name, s.owner_user AS space_owner " +
                    "FROM ma_cloud_file f LEFT JOIN ma_cloud_space s ON s.id = f.space_id ";

    /** 扩展元数据（JSON 字符串）最大长度 */
    private static final int MAX_META_LEN = 128 * 1024;
    /** 分类标识最大长度 */
    private static final int MAX_CATEGORY_LEN = 32;

    @Resource
    private JdbcTemplate jdbcTemplate;
    @Resource
    private RedisUtil redisUtil;
    @Resource
    private CloudSettingsService settings;
    @Resource
    private CloudAccessGuard accessGuard;

    // ------------------------------------------------------------------ 上传与列表

    /** 上传配置文件；spaceId 为空/0 表示个人空间 */
    public Map<String, Object> upload(CloudPrincipal principal, Integer spaceId, String description,
                                      MultipartFile file, HttpServletRequest request) {
        return upload(principal, spaceId, description, file, request, false, null, null, null);
    }

    /**
     * 上传配置文件（支持公开发布与扩展元数据）。
     * 公开文件（isPublic=true）固定落在个人空间（space_id=0），供同软件的其他用户浏览与下载。
     */
    public Map<String, Object> upload(CloudPrincipal principal, Integer spaceId, String description,
                                      MultipartFile file, HttpServletRequest request,
                                      boolean isPublic, String category, String title, String meta) {
        if (file == null || file.isEmpty()) {
            throw new CloudException("请选择要上传的文件");
        }
        int targetSpace = isPublic || spaceId == null ? 0 : spaceId;
        if (targetSpace > 0 && !canUploadToSpace(principal, targetSpace)) {
            throw CloudException.forbidden("你没有该共享空间的上传权限");
        }
        String safeCategory = trimTo(category == null ? "" : category.trim(), MAX_CATEGORY_LEN);
        String safeTitle = trimTo(title == null || title.trim().isEmpty() ? cleanOrigName(file.getOriginalFilename()) : title.trim(), 255);
        String safeMeta = meta == null ? "" : meta;
        if (safeMeta.length() > MAX_META_LEN) {
            throw new CloudException("扩展元数据过大（上限 128KB）");
        }
        long size = file.getSize();
        if (size > settings.getMaxFileBytes()) {
            throw new CloudException("文件大小超过限制（" + (settings.getMaxFileBytes() / 1024 / 1024) + "MB）");
        }
        long used = usedQuota(principal.getSoftId(), principal.getUser());
        if (used + size > settings.getUserQuotaBytes()) {
            throw CloudException.forbidden("存储配额不足，请联系管理员或清理旧文件");
        }

        String origName = cleanOrigName(file.getOriginalFilename());
        String ext = extractExt(origName);
        String storedName = UUID.randomUUID().toString().replace("-", "") + (ext.isEmpty() ? "" : "." + ext);
        Path dir = settings.resolveBaseDir();
        Path tmp;
        Path target;
        try {
            Files.createDirectories(dir);
            tmp = safeResolve(storedName + ".tmp");
            target = safeResolve(storedName);
        } catch (IllegalArgumentException e) {
            throw new CloudException("存储目录配置非法");
        } catch (IOException e) {
            throw new CloudException("创建存储目录失败");
        }

        String sha256;
        try (InputStream in = file.getInputStream();
             OutputStream out = Files.newOutputStream(tmp, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) != -1) {
                digest.update(buf, 0, n);
                out.write(buf, 0, n);
            }
            sha256 = toHex(digest.digest());
        } catch (IOException | NoSuchAlgorithmException e) {
            deleteQuietly(tmp);
            throw new CloudException("写入文件失败");
        }
        try {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            deleteQuietly(tmp);
            throw new CloudException("保存文件失败");
        }

        int audit = settings.isUploadAudit() ? CloudEnums.AUDIT_PENDING : CloudEnums.AUDIT_NONE;
        int now = (int) (System.currentTimeMillis() / 1000);
        try {
            jdbcTemplate.update(
                    "INSERT INTO ma_cloud_file (from_soft_id, space_id, owner_user, orig_name, stored_name, " +
                            "file_size, sha256, content_type, description, category, is_public, title, meta_json, " +
                            "audit_status, status, uploader_ip, add_time) " +
                            "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 1, ?, ?)",
                    principal.getSoftId(), targetSpace, principal.getUser(), origName, storedName, size,
                    sha256, file.getContentType() == null ? "" : file.getContentType(),
                    trimTo(description, 512), safeCategory, isPublic ? 1 : 0, safeTitle, safeMeta,
                    audit, IpUtil.getIpAddr(request), now);
        } catch (RuntimeException e) {
            deleteQuietly(target);
            throw new CloudException("保存文件记录失败");
        }
        Integer fileId = jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        accessGuard.logAccess(principal.getSoftId(), principal.getUser(), "upload", fileId, size,
                IpUtil.getIpAddr(request), origName + (audit == CloudEnums.AUDIT_PENDING ? "（待审核）" : ""));
        return fileView(findFileRow(fileId == null ? 0 : fileId), principal);
    }

    /** 列出公开文件（同软件内所有用户可见；仅返回已启用且审核通过/免审的文件） */
    public List<Map<String, Object>> listPublicFiles(CloudPrincipal principal, String category, String keyword, Integer limit) {
        StringBuilder sql = new StringBuilder(FILE_SELECT)
                .append("WHERE f.from_soft_id = ? AND f.status = 1 AND f.is_public = 1 ")
                .append("AND f.audit_status IN (0, 2) ");
        List<Object> args = new ArrayList<>();
        args.add(principal.getSoftId());
        if (category != null && !category.trim().isEmpty()) {
            sql.append("AND f.category = ? ");
            args.add(category.trim());
        }
        if (keyword != null && !keyword.trim().isEmpty()) {
            sql.append("AND (f.title LIKE ? OR f.description LIKE ? OR f.orig_name LIKE ?) ");
            String like = "%" + keyword.trim() + "%";
            args.add(like);
            args.add(like);
            args.add(like);
        }
        int size = limit == null || limit <= 0 ? 100 : Math.min(limit, 200);
        sql.append("ORDER BY f.add_time DESC, f.id DESC LIMIT ?");
        args.add(size);
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql.toString(), args.toArray());
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            result.add(fileView(row, principal));
        }
        return result;
    }

    /** 获取单个公开文件（同软件内可见，审核中/已拒绝按不存在处理） */
    public Map<String, Object> getPublicFile(CloudPrincipal principal, int fileId) {
        Map<String, Object> row = findFileRow(fileId);
        if (row == null || toInt(row.get("from_soft_id"), -1) != principal.getSoftId()
                || toInt(row.get("status"), 0) != CloudEnums.STATUS_ENABLED
                || toInt(row.get("is_public"), 0) != 1) {
            throw CloudException.notFound("文件不存在或未公开");
        }
        int audit = toInt(row.get("audit_status"), CloudEnums.AUDIT_NONE);
        if (audit != CloudEnums.AUDIT_NONE && audit != CloudEnums.AUDIT_APPROVED) {
            throw CloudException.notFound("文件不存在或未公开");
        }
        return fileView(row, principal);
    }

    /** 已登录用户通过 token 直接下载文件内容（公开文件或本人/授权空间文件） */
    public void downloadFileContent(CloudPrincipal principal, int fileId,
                                    HttpServletRequest request, HttpServletResponse response) throws IOException {
        Map<String, Object> file = findFileRow(fileId);
        if (file == null || toInt(file.get("from_soft_id"), -1) != principal.getSoftId()) {
            writeJson(response, 404, "{\"code\":404,\"success\":false,\"msg\":\"文件不存在\"}");
            return;
        }
        if (!canDownload(principal, file)) {
            writeJson(response, 403, "{\"code\":403,\"success\":false,\"msg\":\"你没有下载该文件的权限\"}");
            return;
        }
        streamFile(file, principal.getSoftId(), principal.getUser(), "content", null, request, response);
    }

    /** 列出个人文件；spaceId 指定时列出该共享空间文件 */
    public List<Map<String, Object>> listFiles(CloudPrincipal principal, Integer spaceId) {
        StringBuilder sql = new StringBuilder(FILE_SELECT)
                .append("WHERE f.from_soft_id = ? AND f.status = 1 ");
        List<Object> args = new ArrayList<>();
        args.add(principal.getSoftId());
        int now = (int) (System.currentTimeMillis() / 1000);
        if (spaceId != null && spaceId > 0) {
            if (!canAccessSpace(principal, spaceId, CloudEnums.PERM_DOWNLOAD)) {
                throw CloudException.forbidden("你没有该共享空间的访问权限");
            }
            sql.append("AND f.space_id = ? ");
            args.add(spaceId);
        } else if (spaceId != null && spaceId == 0) {
            sql.append("AND f.space_id = 0 AND f.owner_user = ? ");
            args.add(principal.getUser());
        } else {
            sql.append("AND ( (f.space_id = 0 AND f.owner_user = ?) " +
                    "OR f.space_id IN (SELECT id FROM ma_cloud_space WHERE from_soft_id = ? " +
                    "AND owner_user = ? AND status = 1) " +
                    "OR f.space_id IN (SELECT space_id FROM ma_cloud_grant WHERE from_soft_id = ? " +
                    "AND grantee_user = ? AND status = 1 AND (expire_time = -1 OR expire_time > ?)) ) ");
            args.add(principal.getUser());
            args.add(principal.getSoftId());
            args.add(principal.getUser());
            args.add(principal.getSoftId());
            args.add(principal.getUser());
            args.add(now);
        }
        sql.append("ORDER BY f.add_time DESC LIMIT 500");
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql.toString(), args.toArray());
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            result.add(fileView(row, principal));
        }
        return result;
    }

    /** 删除文件（本人或共享空间创建者） */
    public void deleteFile(CloudPrincipal principal, int fileId) {
        Map<String, Object> row = findFileRow(fileId);
        if (row == null || !isFileManager(principal, row)) {
            throw CloudException.forbidden("你没有删除该文件的权限");
        }
        jdbcTemplate.update("UPDATE ma_cloud_file SET status = 0 WHERE id = ? AND from_soft_id = ?",
                fileId, principal.getSoftId());
        jdbcTemplate.update("UPDATE ma_cloud_share SET status = 0 WHERE file_id = ?", fileId);
        accessGuard.logAccess(principal.getSoftId(), principal.getUser(), "delete", fileId, 0,
                principal.getIp(), str(row.get("orig_name")));
    }

    /** 管理员删除文件：标记删除、失效分享，并清理磁盘文件 */
    public void adminDeleteFile(int softId, int fileId, String adminUser) {
        Map<String, Object> row = findFileRow(fileId);
        if (row == null || toInt(row.get("from_soft_id"), -1) != softId) {
            throw CloudException.notFound("文件不存在");
        }
        jdbcTemplate.update("UPDATE ma_cloud_file SET status = 0 WHERE id = ?", fileId);
        jdbcTemplate.update("UPDATE ma_cloud_share SET status = 0 WHERE file_id = ?", fileId);
        try {
            deleteQuietly(safeResolve(str(row.get("stored_name"))));
        } catch (IllegalArgumentException e) {
            log.warn("清理配置云磁盘文件失败: fileId={}", fileId);
        }
        accessGuard.logAccess(softId, adminUser, "admin_delete", fileId, 0,
                null, str(row.get("orig_name")));
    }

    // ------------------------------------------------------------------ 共享空间与授权

    public Map<String, Object> createSpace(CloudPrincipal principal, String name, String description) {
        if (name == null || name.trim().isEmpty()) {
            throw new CloudException("空间名称不能为空");
        }
        int now = (int) (System.currentTimeMillis() / 1000);
        jdbcTemplate.update(
                "INSERT INTO ma_cloud_space (from_soft_id, owner_user, name, description, status, add_time) " +
                        "VALUES (?, ?, ?, ?, 1, ?)",
                principal.getSoftId(), principal.getUser(), trimTo(name.trim(), 128),
                trimTo(description, 512), now);
        Integer id = jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        accessGuard.logAccess(principal.getSoftId(), principal.getUser(), "space", null, 0,
                principal.getIp(), "创建共享空间：" + name.trim());
        return Map.of("id", id == null ? 0 : id, "name", name.trim(), "ownerUser", principal.getUser());
    }

    public List<Map<String, Object>> listSpaces(CloudPrincipal principal) {
        int now = (int) (System.currentTimeMillis() / 1000);
        return jdbcTemplate.queryForList(
                "SELECT id, owner_user, name, description, status, add_time FROM ma_cloud_space " +
                        "WHERE from_soft_id = ? AND status = 1 AND (owner_user = ? OR id IN " +
                        "(SELECT space_id FROM ma_cloud_grant WHERE from_soft_id = ? AND grantee_user = ? " +
                        "AND status = 1 AND (expire_time = -1 OR expire_time > ?))) " +
                        "ORDER BY id DESC LIMIT 200",
                principal.getSoftId(), principal.getUser(), principal.getSoftId(), principal.getUser(), now);
    }

    public Map<String, Object> createGrant(CloudPrincipal principal, int spaceId, String granteeUser,
                                           int permission, long expireTime) {
        Map<String, Object> space = findSpaceRow(principal.getSoftId(), spaceId);
        if (space == null || !principal.isOwner(str(space.get("owner_user")))) {
            throw CloudException.forbidden("只有空间创建者可以授权");
        }
        if (granteeUser == null || granteeUser.trim().isEmpty()) {
            throw new CloudException("被授权账号不能为空");
        }
        if (granteeUser.trim().equals(principal.getUser())) {
            throw new CloudException("不能给自己授权");
        }
        if (permission != CloudEnums.PERM_DOWNLOAD && permission != CloudEnums.PERM_UPLOAD
                && permission != CloudEnums.PERM_BOTH) {
            throw new CloudException("权限值非法（1=下载，2=上传，3=下载和上传）");
        }
        if (expireTime != -1 && expireTime <= System.currentTimeMillis() / 1000) {
            throw new CloudException("授权过期时间必须大于当前时间");
        }
        Integer exists = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM ma_user WHERE user = ? AND from_soft_id = ?",
                Integer.class, granteeUser.trim(), principal.getSoftId());
        if (exists == null || exists == 0) {
            throw new CloudException("被授权账号不存在");
        }
        int now = (int) (System.currentTimeMillis() / 1000);
        jdbcTemplate.update(
                "INSERT INTO ma_cloud_grant (from_soft_id, space_id, grantee_user, permission, expire_time, status, add_time) " +
                        "VALUES (?, ?, ?, ?, ?, 1, ?) ON DUPLICATE KEY UPDATE " +
                        "permission = VALUES(permission), expire_time = VALUES(expire_time), status = 1, add_time = VALUES(add_time)",
                principal.getSoftId(), spaceId, granteeUser.trim(), permission, expireTime, now);
        accessGuard.logAccess(principal.getSoftId(), principal.getUser(), "grant", null, 0,
                principal.getIp(), "授权 " + granteeUser.trim() + " 权限=" + permission);
        return Map.of("spaceId", spaceId, "granteeUser", granteeUser.trim(), "permission", permission,
                "expireTime", expireTime);
    }

    public List<Map<String, Object>> listGrants(CloudPrincipal principal, int spaceId) {
        Map<String, Object> space = findSpaceRow(principal.getSoftId(), spaceId);
        if (space == null || !principal.isOwner(str(space.get("owner_user")))) {
            throw CloudException.forbidden("只有空间创建者可以查看授权列表");
        }
        return jdbcTemplate.queryForList(
                "SELECT id, grantee_user, permission, expire_time, status, add_time FROM ma_cloud_grant " +
                        "WHERE from_soft_id = ? AND space_id = ? ORDER BY id DESC LIMIT 200",
                principal.getSoftId(), spaceId);
    }

    public void deleteGrant(CloudPrincipal principal, long grantId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT g.id, s.owner_user FROM ma_cloud_grant g JOIN ma_cloud_space s ON s.id = g.space_id " +
                        "WHERE g.id = ? AND g.from_soft_id = ?", grantId, principal.getSoftId());
        if (rows.isEmpty() || !principal.isOwner(str(rows.get(0).get("owner_user")))) {
            throw CloudException.forbidden("你没有撤销该授权的权限");
        }
        jdbcTemplate.update("UPDATE ma_cloud_grant SET status = 0 WHERE id = ?", grantId);
    }

    // ------------------------------------------------------------------ 分享链接与下载申请

    public Map<String, Object> createShare(CloudPrincipal principal, int fileId, long expireTime, int maxDownloads) {
        Map<String, Object> file = findFileRow(fileId);
        if (file == null || !canDownload(principal, file)) {
            throw CloudException.forbidden("你没有分享该文件的权限");
        }
        int audit = toInt(file.get("audit_status"), CloudEnums.AUDIT_NONE);
        if (audit != CloudEnums.AUDIT_NONE && audit != CloudEnums.AUDIT_APPROVED) {
            throw new CloudException("文件审核中或已被拒绝，暂不能分享");
        }
        if (expireTime != -1 && expireTime <= System.currentTimeMillis() / 1000) {
            throw new CloudException("过期时间必须大于当前时间");
        }
        if (maxDownloads <= 0 && maxDownloads != -1) {
            throw new CloudException("下载次数限制必须大于0或为-1（不限）");
        }
        String token = "sh_" + UUID.randomUUID().toString().replace("-", "")
                + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        int status = settings.isDownloadAudit() ? CloudEnums.SHARE_PENDING : CloudEnums.SHARE_ENABLED;
        int now = (int) (System.currentTimeMillis() / 1000);
        jdbcTemplate.update(
                "INSERT INTO ma_cloud_share (from_soft_id, file_id, owner_user, share_token, expire_time, " +
                        "max_downloads, download_count, status, add_time) VALUES (?, ?, ?, ?, ?, ?, 0, ?, ?)",
                principal.getSoftId(), fileId, principal.getUser(), token, expireTime, maxDownloads, status, now);
        accessGuard.logAccess(principal.getSoftId(), principal.getUser(), "share", fileId, 0,
                principal.getIp(), token);
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("id", jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Integer.class));
        view.put("token", token);
        view.put("shareUrl", shareUrl(token));
        view.put("status", status);
        view.put("statusDesc", status == CloudEnums.SHARE_PENDING ? "待审核" : "已启用");
        view.put("expireTime", expireTime);
        view.put("maxDownloads", maxDownloads);
        return view;
    }

    public List<Map<String, Object>> listShares(CloudPrincipal principal, Integer fileId) {
        StringBuilder sql = new StringBuilder(
                "SELECT id, file_id, share_token, expire_time, max_downloads, download_count, status, add_time " +
                        "FROM ma_cloud_share WHERE from_soft_id = ? AND owner_user = ? ");
        List<Object> args = new ArrayList<>();
        args.add(principal.getSoftId());
        args.add(principal.getUser());
        if (fileId != null && fileId > 0) {
            sql.append("AND file_id = ? ");
            args.add(fileId);
        }
        sql.append("ORDER BY id DESC LIMIT 200");
        return jdbcTemplate.queryForList(sql.toString(), args.toArray());
    }

    public void disableShare(CloudPrincipal principal, long shareId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT owner_user FROM ma_cloud_share WHERE id = ? AND from_soft_id = ?",
                shareId, principal.getSoftId());
        if (rows.isEmpty() || !principal.isOwner(str(rows.get(0).get("owner_user")))) {
            throw CloudException.forbidden("你没有管理该分享链接的权限");
        }
        jdbcTemplate.update("UPDATE ma_cloud_share SET status = 0 WHERE id = ?", shareId);
    }

    /** 申请下载：需审核时生成待审申请，否则直接签发票据 */
    public Map<String, Object> requestDownload(CloudPrincipal principal, int fileId) {
        Map<String, Object> file = findFileRow(fileId);
        if (file == null || !canDownload(principal, file)) {
            throw CloudException.forbidden("你没有下载该文件的权限");
        }
        int audit = toInt(file.get("audit_status"), CloudEnums.AUDIT_NONE);
        if (audit != CloudEnums.AUDIT_NONE && audit != CloudEnums.AUDIT_APPROVED
                && !principal.isOwner(str(file.get("owner_user")))) {
            throw new CloudException("文件审核中或已被拒绝，暂不能下载");
        }
        if (!settings.isDownloadAudit()) {
            return ticketView(issueTicket(principal.getSoftId(), fileId, principal.getUser(), "ticket", null));
        }
        int now = (int) (System.currentTimeMillis() / 1000);
        jdbcTemplate.update(
                "INSERT INTO ma_cloud_download_request (from_soft_id, file_id, user_account, status, add_time) " +
                        "VALUES (?, ?, ?, 1, ?)", principal.getSoftId(), fileId, principal.getUser(), now);
        accessGuard.logAccess(principal.getSoftId(), principal.getUser(), "download_request", fileId, 0,
                principal.getIp(), "申请下载审核");
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("requestId", jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Integer.class));
        view.put("status", CloudEnums.AUDIT_PENDING);
        view.put("statusDesc", "待管理员审核");
        return view;
    }

    public List<Map<String, Object>> listDownloadRequests(CloudPrincipal principal) {
        int now = (int) (System.currentTimeMillis() / 1000);
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT r.id, r.file_id, r.status, r.ticket, r.expire_time, r.audit_remark, r.add_time, " +
                        "f.orig_name, f.file_size " +
                        "FROM ma_cloud_download_request r LEFT JOIN ma_cloud_file f ON f.id = r.file_id " +
                        "WHERE r.from_soft_id = ? AND r.user_account = ? ORDER BY r.id DESC LIMIT 100",
                principal.getSoftId(), principal.getUser());
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> view = new LinkedHashMap<>(row);
            String ticket = str(row.get("ticket"));
            long expire = toLong(row.get("expire_time"));
            view.put("statusDesc", CloudEnums.auditDesc(toInt(row.get("status"), CloudEnums.AUDIT_PENDING)));
            if (toInt(row.get("status"), 0) == CloudEnums.AUDIT_APPROVED && !ticket.isEmpty() && expire > now) {
                view.put("downloadUrl", ticketUrl(ticket));
            } else {
                view.put("downloadUrl", "");
            }
            result.add(view);
        }
        return result;
    }

    /** 管理员审核通过后由管理端调用：签发票据 */
    public String approveTicket(int softId, int fileId, String user) {
        return issueTicket(softId, fileId, user, "ticket", null);
    }

    private String issueTicket(int softId, int fileId, String user, String source, Long shareId) {
        String ticket = "ct_" + UUID.randomUUID().toString().replace("-", "")
                + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        CloudTicket value = new CloudTicket();
        value.setSoftId(softId);
        value.setFileId(fileId);
        value.setUser(user);
        value.setSource(source);
        value.setShareId(shareId);
        long now = System.currentTimeMillis() / 1000;
        value.setExpireTime(now + settings.getTicketTtl());
        redisUtil.set("cloud:ticket:" + ticket, value, settings.getTicketTtl());
        return ticket;
    }

    private Map<String, Object> ticketView(String ticket) {
        Object cached = redisUtil.get("cloud:ticket:" + ticket);
        CloudTicket value = cached instanceof CloudTicket t ? t : null;
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("status", CloudEnums.AUDIT_APPROVED);
        view.put("statusDesc", "已通过");
        view.put("ticket", ticket);
        view.put("downloadUrl", ticketUrl(ticket));
        view.put("expireTime", value == null ? 0 : value.getExpireTime());
        view.put("expireIn", settings.getTicketTtl());
        return view;
    }

    // ------------------------------------------------------------------ 下载流

    /** 通过 /cloud/downloadTicket 签发的票据下载 */
    public void serveTicket(String ticket, HttpServletRequest request, HttpServletResponse response) throws IOException {
        Object cached = ticket == null || ticket.trim().isEmpty() ? null : redisUtil.get("cloud:ticket:" + ticket.trim());
        if (!(cached instanceof CloudTicket value)) {
            writeJson(response, 401, Result401("下载票据无效或已过期"));
            return;
        }
        if (value.getExpireTime() < System.currentTimeMillis() / 1000) {
            writeJson(response, 401, Result401("下载票据已过期"));
            return;
        }
        Map<String, Object> file = findFileRow(value.getFileId());
        if (file == null || toInt(file.get("from_soft_id"), -1) != value.getSoftId()) {
            writeJson(response, 404, "{\"code\":404,\"success\":false,\"msg\":\"文件不存在\"}");
            return;
        }
        streamFile(file, value.getSoftId(), value.getUser(), "ticket", null, request, response);
    }

    /** 分享直链下载：token 即凭证，可设有效期与下载次数 */
    public void serveShare(String token, HttpServletRequest request, HttpServletResponse response) throws IOException {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT id, from_soft_id, file_id, expire_time, max_downloads, download_count, status " +
                        "FROM ma_cloud_share WHERE share_token = ?", token);
        if (rows.isEmpty()) {
            writeJson(response, 404, "{\"code\":404,\"success\":false,\"msg\":\"分享链接不存在\"}");
            return;
        }
        Map<String, Object> share = rows.get(0);
        int status = toInt(share.get("status"), 0);
        if (status == CloudEnums.SHARE_PENDING) {
            writeJson(response, 403, "{\"code\":403,\"success\":false,\"msg\":\"分享链接待管理员审核\"}");
            return;
        }
        if (status == CloudEnums.AUDIT_REJECTED || status == CloudEnums.STATUS_DISABLED) {
            writeJson(response, 403, "{\"code\":403,\"success\":false,\"msg\":\"分享链接已失效\"}");
            return;
        }
        long expire = toLong(share.get("expire_time"));
        if (expire != -1 && expire < System.currentTimeMillis() / 1000) {
            writeJson(response, 403, "{\"code\":403,\"success\":false,\"msg\":\"分享链接已过期\"}");
            return;
        }
        int max = toInt(share.get("max_downloads"), -1);
        int used = toInt(share.get("download_count"), 0);
        if (max != -1 && used >= max) {
            writeJson(response, 429, "{\"code\":429,\"success\":false,\"msg\":\"分享链接下载次数已用完\"}");
            return;
        }
        Map<String, Object> file = findFileRow(toInt(share.get("file_id"), 0));
        if (file == null) {
            writeJson(response, 404, "{\"code\":404,\"success\":false,\"msg\":\"文件不存在\"}");
            return;
        }
        accessGuard.checkLoginRate(request);
        streamFile(file, toInt(share.get("from_soft_id"), 0), str(share.get("owner_user")),
                "share", toLong(share.get("id")), request, response);
    }

    private void streamFile(Map<String, Object> file, int softId, String user, String source, Long shareId,
                            HttpServletRequest request, HttpServletResponse response) throws IOException {
        int status = toInt(file.get("status"), 0);
        int audit = toInt(file.get("audit_status"), CloudEnums.AUDIT_NONE);
        if (status != CloudEnums.STATUS_ENABLED || (audit != CloudEnums.AUDIT_NONE && audit != CloudEnums.AUDIT_APPROVED)) {
            writeJson(response, 403, "{\"code\":403,\"success\":false,\"msg\":\"文件不可用\"}");
            return;
        }
        Path path;
        try {
            path = safeResolve(str(file.get("stored_name")));
        } catch (IllegalArgumentException e) {
            writeJson(response, 400, "{\"code\":400,\"success\":false,\"msg\":\"文件路径非法\"}");
            return;
        }
        if (!Files.exists(path) || !Files.isRegularFile(path)) {
            writeJson(response, 404, "{\"code\":404,\"success\":false,\"msg\":\"文件不存在\"}");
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
                writeJson(response, 416, "{\"code\":416,\"success\":false,\"msg\":\"Range不合法\"}");
                return;
            }
            start = range[0];
            end = range[1];
            partial = true;
        }
        long remaining = accessGuard.remainingTraffic(softId, user);
        if (remaining <= 0) {
            writeJson(response, 429, "{\"code\":429,\"success\":false,\"msg\":\"今日下载流量已用完\"}");
            return;
        }
        long allowedEnd = Math.min(end, start + remaining - 1);
        if (allowedEnd < start) {
            writeJson(response, 429, "{\"code\":429,\"success\":false,\"msg\":\"剩余流量不足\"}");
            return;
        }
        long length = allowedEnd - start + 1;
        boolean head = "HEAD".equalsIgnoreCase(request.getMethod());
        response.setStatus(partial ? HttpServletResponse.SC_PARTIAL_CONTENT : HttpServletResponse.SC_OK);
        response.setContentType(contentType(file));
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION,
                org.springframework.http.ContentDisposition.attachment()
                        .filename(str(file.get("orig_name")), StandardCharsets.UTF_8).build().toString());
        response.setHeader(HttpHeaders.ACCEPT_RANGES, "bytes");
        response.setHeader(HttpHeaders.CONTENT_LENGTH, String.valueOf(length));
        if (partial) {
            response.setHeader(HttpHeaders.CONTENT_RANGE, "bytes " + start + "-" + allowedEnd + "/" + size);
        }
        if (head || size == 0) {
            return;
        }

        long transferred = 0;
        try (RandomAccessFile raf = new RandomAccessFile(path.toFile(), "r");
             OutputStream out = response.getOutputStream()) {
            raf.seek(start);
            byte[] buf = new byte[64 * 1024];
            long left = length;
            while (left > 0) {
                int n = raf.read(buf, 0, (int) Math.min(buf.length, left));
                if (n == -1) {
                    break;
                }
                out.write(buf, 0, n);
                left -= n;
                transferred += n;
            }
            out.flush();
        } catch (IOException e) {
            log.info("配置云下载中断: fileId={}, msg={}", file.get("id"), e.getMessage());
        } finally {
            if (transferred > 0) {
                accessGuard.consumeTraffic(softId, user, transferred);
                accessGuard.logAccess(softId, user, "download", toInt(file.get("id"), 0), transferred,
                        IpUtil.getIpAddr(request), source + (shareId == null ? "" : ":" + shareId));
                if (shareId != null) {
                    jdbcTemplate.update("UPDATE ma_cloud_share SET download_count = download_count + 1 WHERE id = ?", shareId);
                }
            }
        }
    }

    // ------------------------------------------------------------------ 内部工具

    public Map<String, Object> findFileRow(int fileId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(FILE_SELECT + "WHERE f.id = ?", fileId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private Map<String, Object> fileView(Map<String, Object> row, CloudPrincipal principal) {
        if (row == null) {
            return new LinkedHashMap<>();
        }
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("id", toInt(row.get("id"), 0));
        view.put("spaceId", toInt(row.get("space_id"), 0));
        view.put("spaceName", str(row.get("space_name")));
        view.put("ownerUser", str(row.get("owner_user")));
        view.put("fileName", str(row.get("orig_name")));
        view.put("fileSize", toLong(row.get("file_size")));
        view.put("sha256", str(row.get("sha256")));
        view.put("description", str(row.get("description")));
        view.put("category", str(row.get("category")));
        view.put("public", toInt(row.get("is_public"), 0) == 1);
        view.put("title", str(row.get("title")));
        view.put("meta", str(row.get("meta_json")));
        view.put("auditStatus", toInt(row.get("audit_status"), CloudEnums.AUDIT_NONE));
        view.put("auditDesc", CloudEnums.auditDesc(toInt(row.get("audit_status"), CloudEnums.AUDIT_NONE)));
        view.put("addTime", toLong(row.get("add_time")));
        view.put("canDownload", canDownload(principal, row));
        view.put("canManage", isFileManager(principal, row));
        return view;
    }

    private boolean isFileManager(CloudPrincipal principal, Map<String, Object> row) {
        if (principal.isOwner(str(row.get("owner_user")))) {
            return true;
        }
        int spaceId = toInt(row.get("space_id"), 0);
        return spaceId > 0 && principal.isOwner(str(row.get("space_owner")));
    }

    private boolean canDownload(CloudPrincipal principal, Map<String, Object> row) {
        if (toInt(row.get("from_soft_id"), -1) != principal.getSoftId()) {
            return false;
        }
        int audit = toInt(row.get("audit_status"), CloudEnums.AUDIT_NONE);
        boolean owner = principal.isOwner(str(row.get("owner_user")));
        if (audit != CloudEnums.AUDIT_NONE && audit != CloudEnums.AUDIT_APPROVED && !owner) {
            return false;
        }
        // 公开文件：同软件内任意已登录用户（from_soft_id 已在前文校验）均可下载
        if (toInt(row.get("is_public"), 0) == 1) {
            return true;
        }
        if (owner) {
            return true;
        }
        int spaceId = toInt(row.get("space_id"), 0);
        return spaceId > 0 && canAccessSpace(principal, spaceId, CloudEnums.PERM_DOWNLOAD);
    }

    private boolean canUploadToSpace(CloudPrincipal principal, int spaceId) {
        return canAccessSpace(principal, spaceId, CloudEnums.PERM_UPLOAD);
    }

    private boolean canAccessSpace(CloudPrincipal principal, int spaceId, int permission) {
        Map<String, Object> space = findSpaceRow(principal.getSoftId(), spaceId);
        if (space == null || toInt(space.get("status"), 0) != CloudEnums.STATUS_ENABLED) {
            return false;
        }
        if (principal.isOwner(str(space.get("owner_user")))) {
            return true;
        }
        List<Map<String, Object>> grants = jdbcTemplate.queryForList(
                "SELECT permission, expire_time FROM ma_cloud_grant WHERE from_soft_id = ? AND space_id = ? " +
                        "AND grantee_user = ? AND status = 1",
                principal.getSoftId(), spaceId, principal.getUser());
        if (grants.isEmpty()) {
            return false;
        }
        Map<String, Object> grant = grants.get(0);
        long expire = toLong(grant.get("expire_time"));
        if (expire != -1 && expire < System.currentTimeMillis() / 1000) {
            return false;
        }
        return CloudEnums.hasPermission(toInt(grant.get("permission"), 0), permission);
    }

    private Map<String, Object> findSpaceRow(int softId, int spaceId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT id, from_soft_id, owner_user, name, status FROM ma_cloud_space WHERE id = ? AND from_soft_id = ?",
                spaceId, softId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private long usedQuota(int softId, String user) {
        try {
            Long used = jdbcTemplate.queryForObject(
                    "SELECT COALESCE(SUM(file_size), 0) FROM ma_cloud_file " +
                            "WHERE from_soft_id = ? AND owner_user = ? AND status = 1",
                    Long.class, softId, user);
            return used == null ? 0 : used;
        } catch (Exception e) {
            log.warn("统计配置云配额失败，按已超限处理: {}", e.getMessage());
            return Long.MAX_VALUE;
        }
    }

    private Path safeResolve(String name) {
        Path dir = settings.resolveBaseDir();
        Path path = dir.resolve(name).normalize();
        if (!path.startsWith(dir)) {
            throw new IllegalArgumentException("非法文件路径");
        }
        return path;
    }

    private String shareUrl(String token) {
        String prefix = settings.getUrlPrefix();
        if (!prefix.endsWith("/")) {
            prefix += "/";
        }
        return prefix + token;
    }

    private String ticketUrl(String ticket) {
        String prefix = settings.getUrlPrefix();
        if (prefix.contains("/s/")) {
            prefix = prefix.replace("/s/", "/dl/");
        } else if (!prefix.endsWith("/")) {
            prefix += "/";
        }
        return prefix + URLEncoder.encode(ticket, StandardCharsets.UTF_8);
    }

    private static String contentType(Map<String, Object> file) {
        String value = str(file.get("content_type"));
        return value.isEmpty() ? "application/octet-stream" : value;
    }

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

    private static String Result401(String msg) {
        return "{\"code\":401,\"success\":false,\"msg\":\"" + msg + "\"}";
    }

    private static void writeJson(HttpServletResponse response, int status, String json) throws IOException {
        response.setStatus(status);
        response.setCharacterEncoding("UTF-8");
        response.setContentType("application/json; charset=UTF-8");
        response.getWriter().write(json);
        response.getWriter().flush();
    }

    private static void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException e) {
            log.warn("删除配置云临时文件失败: {}", path);
        }
    }

    private static String cleanOrigName(String name) {
        if (name == null || name.trim().isEmpty()) {
            return "file";
        }
        String n = name.replace('\\', '/');
        int idx = n.lastIndexOf('/');
        if (idx >= 0) {
            n = n.substring(idx + 1);
        }
        n = n.replaceAll("[\\r\\n\\t]", "_").trim();
        if (n.isEmpty()) {
            n = "file";
        }
        return n.length() > 255 ? n.substring(n.length() - 255) : n;
    }

    private static String extractExt(String name) {
        int idx = name.lastIndexOf('.');
        if (idx <= 0 || idx >= name.length() - 1) {
            return "";
        }
        String ext = name.substring(idx + 1).toLowerCase();
        return ext.matches("[a-z0-9]{1,10}") ? ext : "";
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }

    private static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }

    private static String trimTo(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() <= max ? value : value.substring(0, max);
    }

    private static int toInt(Object value, int defaultValue) {
        return value instanceof Number number ? number.intValue() : defaultValue;
    }

    private static long toLong(Object value) {
        return value instanceof Number number ? number.longValue() : 0L;
    }

    private static String str(Object value) {
        return value == null ? "" : String.valueOf(value);
    }
}

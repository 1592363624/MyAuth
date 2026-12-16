package cn.daenx.myauth.cloud;

import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 配置云管理端：审核队列、审核动作、文件治理与概览统计。
 *
 * 审核动作全部写访问日志；下载审核通过时才签发短期票据，拒绝则不签发，
 * 避免出现「已拒绝但仍能下载」的旁路。
 *
 * @author Shell
 */
@Slf4j
@Service
public class CloudAdminService {

    @Resource
    private JdbcTemplate jdbcTemplate;
    @Resource
    private CloudFileService fileService;
    @Resource
    private CloudAccessGuard accessGuard;
    @Resource
    private CloudSettingsService settings;

    /** type: upload / download；status 默认待审核 */
    public List<Map<String, Object>> listAudits(String type, Integer status) {
        int targetStatus = status == null ? CloudEnums.AUDIT_PENDING : status;
        if (CloudEnums.AUDIT_TYPE_UPLOAD.equals(type)) {
            return jdbcTemplate.queryForList(
                    "SELECT f.id, 'upload' AS auditType, f.orig_name AS fileName, f.owner_user AS userAccount, " +
                            "f.audit_status AS auditStatus, f.audit_remark AS auditRemark, f.add_time AS addTime, " +
                            "s.name AS softName, f.from_soft_id AS softId, f.file_size AS fileSize, sp.name AS spaceName " +
                            "FROM ma_cloud_file f LEFT JOIN ma_soft s ON s.id = f.from_soft_id " +
                            "LEFT JOIN ma_cloud_space sp ON sp.id = f.space_id " +
                            "WHERE f.status = 1 AND f.audit_status = ? ORDER BY f.id DESC LIMIT 500",
                    targetStatus);
        }
        if (CloudEnums.AUDIT_TYPE_DOWNLOAD.equals(type)) {
            String requestSql =
                    "SELECT r.id, 'download' AS auditType, 'request' AS source, f.orig_name AS fileName, " +
                            "r.user_account AS userAccount, r.status AS auditStatus, r.audit_remark AS auditRemark, " +
                            "r.add_time AS addTime, s.name AS softName, r.from_soft_id AS softId, " +
                            "f.file_size AS fileSize FROM ma_cloud_download_request r " +
                            "LEFT JOIN ma_cloud_file f ON f.id = r.file_id " +
                            "LEFT JOIN ma_soft s ON s.id = r.from_soft_id WHERE r.status = ?";
            String shareSql =
                    "SELECT sh.id, 'download' AS auditType, 'share' AS source, f.orig_name AS fileName, " +
                            "sh.owner_user AS userAccount, sh.status AS auditStatus, '' AS auditRemark, " +
                            "sh.add_time AS addTime, s.name AS softName, sh.from_soft_id AS softId, " +
                            "f.file_size AS fileSize FROM ma_cloud_share sh " +
                            "LEFT JOIN ma_cloud_file f ON f.id = sh.file_id " +
                            "LEFT JOIN ma_soft s ON s.id = sh.from_soft_id WHERE sh.status = ?";
            if (status == null) {
                return jdbcTemplate.queryForList(
                        requestSql + " UNION ALL " + shareSql +
                                " ORDER BY addTime DESC LIMIT 500",
                        CloudEnums.AUDIT_PENDING, CloudEnums.SHARE_PENDING);
            }
            if (targetStatus == CloudEnums.AUDIT_PENDING) {
                return jdbcTemplate.queryForList(requestSql, targetStatus);
            }
            if (targetStatus == CloudEnums.SHARE_PENDING) {
                return jdbcTemplate.queryForList(shareSql, targetStatus);
            }
            return jdbcTemplate.queryForList(requestSql + " UNION ALL " + shareSql +
                    " ORDER BY addTime DESC LIMIT 500", targetStatus, targetStatus);
        }
        throw new CloudException("审核类型非法");
    }

    /** 审核上传文件、下载申请或分享链接 */
    public Map<String, Object> audit(String type, long id, boolean approve, String remark, String adminUser,
                                     String source) {
        String safeRemark = remark == null ? "" : remark.length() > 255 ? remark.substring(0, 255) : remark;
        int target = approve ? CloudEnums.AUDIT_APPROVED : CloudEnums.AUDIT_REJECTED;
        int softId;
        String user;
        Integer fileId;
        if (CloudEnums.AUDIT_TYPE_UPLOAD.equals(type)) {
            List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                    "SELECT id, from_soft_id, owner_user, audit_status FROM ma_cloud_file WHERE id = ?", id);
            if (rows.isEmpty()) {
                throw CloudException.notFound("审核记录不存在");
            }
            Map<String, Object> row = rows.get(0);
            if (toInt(row.get("audit_status"), -1) != CloudEnums.AUDIT_PENDING) {
                throw new CloudException("该记录已审核，请勿重复操作");
            }
            softId = toInt(row.get("from_soft_id"), 0);
            user = str(row.get("owner_user"));
            fileId = toInt(row.get("id"), 0);
            jdbcTemplate.update("UPDATE ma_cloud_file SET audit_status = ?, audit_remark = ? WHERE id = ?",
                    target, safeRemark, id);
            if (!approve) {
                jdbcTemplate.update("UPDATE ma_cloud_share SET status = 0 WHERE file_id = ?", id);
            }
        } else if (CloudEnums.AUDIT_TYPE_DOWNLOAD.equals(type) && "share".equals(source)) {
            List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                    "SELECT id, from_soft_id, file_id, owner_user, status FROM ma_cloud_share WHERE id = ?", id);
            if (rows.isEmpty()) {
                throw CloudException.notFound("审核记录不存在");
            }
            Map<String, Object> row = rows.get(0);
            if (toInt(row.get("status"), -1) != CloudEnums.SHARE_PENDING) {
                throw new CloudException("该分享链接已审核，请勿重复操作");
            }
            softId = toInt(row.get("from_soft_id"), 0);
            user = str(row.get("owner_user"));
            fileId = toInt(row.get("file_id"), 0);
            target = approve ? CloudEnums.SHARE_ENABLED : CloudEnums.SHARE_REJECTED;
            jdbcTemplate.update("UPDATE ma_cloud_share SET status = ? WHERE id = ?", target, id);
        } else if (CloudEnums.AUDIT_TYPE_DOWNLOAD.equals(type)) {
            List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                    "SELECT id, from_soft_id, file_id, user_account, status FROM ma_cloud_download_request WHERE id = ?", id);
            if (rows.isEmpty()) {
                throw CloudException.notFound("审核记录不存在");
            }
            Map<String, Object> row = rows.get(0);
            if (toInt(row.get("status"), -1) != CloudEnums.AUDIT_PENDING) {
                throw new CloudException("该记录已审核，请勿重复操作");
            }
            softId = toInt(row.get("from_soft_id"), 0);
            user = str(row.get("user_account"));
            fileId = toInt(row.get("file_id"), 0);
            if (approve) {
                String ticket = fileService.approveTicket(softId, fileId, user);
                long expire = System.currentTimeMillis() / 1000 + settings.getTicketTtl();
                jdbcTemplate.update(
                        "UPDATE ma_cloud_download_request SET status = ?, audit_remark = ?, ticket = ?, expire_time = ? WHERE id = ?",
                        target, safeRemark, ticket, expire, id);
            } else {
                jdbcTemplate.update(
                        "UPDATE ma_cloud_download_request SET status = ?, audit_remark = ?, ticket = '', expire_time = 0 WHERE id = ?",
                        target, safeRemark, id);
            }
        } else {
            throw new CloudException("审核类型非法");
        }
        accessGuard.logAccess(softId, adminUser, "audit", fileId, 0, null,
                type + ":" + (source == null ? "request" : source) + " id=" + id + " " +
                        (approve ? "通过" : "拒绝") + " " + safeRemark);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", id);
        result.put("type", type);
        result.put("status", target);
        result.put("statusDesc", "share".equals(source)
                ? (approve ? "已启用" : "已拒绝")
                : CloudEnums.auditDesc(target));
        return result;
    }

    /** 管理端文件列表（可按软件、账号、审核状态过滤） */
    public List<Map<String, Object>> listFiles(Integer softId, String user, Integer auditStatus) {
        StringBuilder sql = new StringBuilder(
                "SELECT f.id, f.from_soft_id, f.space_id, f.owner_user, f.orig_name, f.file_size, " +
                        "f.audit_status, f.audit_remark, f.status, f.add_time, s.name AS softName, sp.name AS spaceName " +
                        "FROM ma_cloud_file f LEFT JOIN ma_soft s ON s.id = f.from_soft_id " +
                        "LEFT JOIN ma_cloud_space sp ON sp.id = f.space_id WHERE f.status = 1 ");
        List<Object> args = new ArrayList<>();
        if (softId != null && softId > 0) {
            sql.append("AND f.from_soft_id = ? ");
            args.add(softId);
        }
        if (user != null && !user.trim().isEmpty()) {
            sql.append("AND f.owner_user = ? ");
            args.add(user.trim());
        }
        if (auditStatus != null) {
            sql.append("AND f.audit_status = ? ");
            args.add(auditStatus);
        }
        sql.append("ORDER BY f.id DESC LIMIT 300");
        return jdbcTemplate.queryForList(sql.toString(), args.toArray());
    }

    public void deleteFile(long fileId, String adminUser) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT from_soft_id FROM ma_cloud_file WHERE id = ?", fileId);
        if (rows.isEmpty()) {
            throw CloudException.notFound("文件不存在");
        }
        fileService.adminDeleteFile(toInt(rows.get(0).get("from_soft_id"), 0), (int) fileId, adminUser);
    }

    public Map<String, Object> overview() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("pendingUpload", count("SELECT COUNT(*) FROM ma_cloud_file WHERE status = 1 AND audit_status = 1"));
        result.put("pendingDownload", count("SELECT COUNT(*) FROM ma_cloud_download_request WHERE status = 1"));
        result.put("totalFiles", count("SELECT COUNT(*) FROM ma_cloud_file WHERE status = 1"));
        result.put("totalShares", count("SELECT COUNT(*) FROM ma_cloud_share WHERE status = 1"));
        result.put("todayDownloads", count("SELECT COUNT(*) FROM ma_cloud_access_log WHERE action = 'download' " +
                "AND add_time >= UNIX_TIMESTAMP(CURDATE())"));
        return result;
    }

    private long count(String sql) {
        try {
            Long value = jdbcTemplate.queryForObject(sql, Long.class);
            return value == null ? 0 : value;
        } catch (Exception e) {
            log.warn("统计配置云数据失败: {}", e.getMessage());
            return 0;
        }
    }

    private static int toInt(Object value, int defaultValue) {
        return value instanceof Number number ? number.intValue() : defaultValue;
    }

    private static String str(Object value) {
        return value == null ? "" : String.valueOf(value);
    }
}

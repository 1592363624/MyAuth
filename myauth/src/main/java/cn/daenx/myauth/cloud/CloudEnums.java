package cn.daenx.myauth.cloud;

/**
 * 配置云模块常量。
 *
 * 审核状态、权限位、文件状态集中定义，避免散落在 SQL / Controller 中的魔法数字。
 *
 * @author Shell
 */
public final class CloudEnums {

    private CloudEnums() {
    }

    /** 审核状态：文件与下载请求共用 */
    public static final int AUDIT_NONE = 0;      // 无需审核 / 已放行
    public static final int AUDIT_PENDING = 1;   // 待审核
    public static final int AUDIT_APPROVED = 2;  // 已通过
    public static final int AUDIT_REJECTED = 3;  // 已拒绝

    /** 通用状态 */
    public static final int STATUS_DISABLED = 0;
    public static final int STATUS_ENABLED = 1;

    /** 分享链接状态（与审核状态区分，避免数字冲突） */
    public static final int SHARE_DISABLED = 0;
    public static final int SHARE_ENABLED = 1;
    public static final int SHARE_PENDING = 2;
    public static final int SHARE_REJECTED = 3;

    /** 权限位（可叠加）：1=下载，2=上传 */
    public static final int PERM_DOWNLOAD = 1;
    public static final int PERM_UPLOAD = 2;
    public static final int PERM_BOTH = PERM_DOWNLOAD | PERM_UPLOAD;

    /** 审核类型 */
    public static final String AUDIT_TYPE_UPLOAD = "upload";
    public static final String AUDIT_TYPE_DOWNLOAD = "download";

    /** 管理端审核页菜单 ID（固定 UUID，迁移脚本幂等写入） */
    public static final String AUDIT_MENU_ID = "a7f3c2d1-9e64-4b8a-9f21-6d0e5c8b4a11";
    /** 侧边栏 IA 重构后「日志与审计 → 内容审核」分组 ID（固定 UUID） */
    public static final String AUDIT_MENU_PARENT_ID = "e5f6a7b8-c9d0-4e12-8f34-000000000103";
    /** 用户配置中心菜单 ID（如后续需要挂到后台导航可复用） */
    public static final String CENTER_MENU_ID = "b8e4d3c2-0f75-4c9b-8032-7e1f6d9c5b22";

    public static String auditDesc(int status) {
        return switch (status) {
            case AUDIT_PENDING -> "待审核";
            case AUDIT_APPROVED -> "已通过";
            case AUDIT_REJECTED -> "已拒绝";
            default -> "无需审核";
        };
    }

    public static boolean hasPermission(int permission, int bit) {
        return (permission & bit) == bit;
    }
}

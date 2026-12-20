package cn.daenx.myauth.configbucket;

import lombok.Data;

import java.io.Serializable;

/**
 * 配置桶已认证身份。
 *
 * site=网站账号（site_user_id + username）；admin=管理员账号（site_user_id + username）；
 * soft=软件账号（from_soft_id + user_account）。
 * 三类账号在权限判断时统一落到「账号标识」accountKey，可直接用于 ma_config_bucket_member 匹配。
 *
 * @author Shell
 */
@Data
public class BucketPrincipal implements Serializable {

    private static final long serialVersionUID = 1L;

    public static final String TYPE_SITE = "site";
    public static final String TYPE_ADMIN = "admin";
    public static final String TYPE_SOFT = "soft";

    private String accountType;
    /** site=ma_site_user.id；admin=ma_admin.id */
    private int siteUserId;
    private int fromSoftId;
    private String userAccount;
    private String username;
    private String token;
    private long expireTime;
    private String ip;

    public String accountKey() {
        return TYPE_SOFT.equals(accountType) ? userAccount : String.valueOf(siteUserId);
    }

    public String displayName() {
        return TYPE_SOFT.equals(accountType) ? userAccount : username;
    }
}

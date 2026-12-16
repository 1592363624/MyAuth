package cn.daenx.myauth.cloud;

import lombok.Data;

import java.io.Serializable;

/**
 * 配置云已认证身份。Redis 会话与请求 attribute 均使用此对象。
 *
 * @author Shell
 */
@Data
public class CloudPrincipal implements Serializable {

    private static final long serialVersionUID = 1L;

    private int softId;
    private String skey;
    private String user;
    private String token;
    /** SESSION=配置云登录票据；SDK=客户端 /soft/login 票据 */
    private String source;
    private long expireTime;
    private String ip;

    public boolean isOwner(String owner) {
        return user != null && user.equals(owner);
    }
}

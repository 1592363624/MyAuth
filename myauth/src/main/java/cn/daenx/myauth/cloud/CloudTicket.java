package cn.daenx.myauth.cloud;

import lombok.Data;

import java.io.Serializable;

/**
 * 配置云临时下载票据（存 Redis，带过期时间）。
 *
 * @author Shell
 */
@Data
public class CloudTicket implements Serializable {

    private static final long serialVersionUID = 1L;

    private int softId;
    private int fileId;
    private String user;
    private long expireTime;
    /** 来源：ticket=接口申请，share=分享链接 */
    private String source;
    /** 分享链接 ID，source=share 时有值 */
    private Long shareId;
}

package cn.daenx.myauth.main.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.activerecord.Model;
import lombok.Data;
import lombok.experimental.Accessors;

/**
 * <p>
 *
 * </p>
 *
 * @author DaenMax
 * @since 2022-01-06
 */
@Data
@Accessors(chain = true)
@TableName("ma_version")
public class Version extends Model {

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Integer id;

    private String ver;

    private String vkey;

    /**
     * 所属软件id
     */
    private Integer fromSoftId;

    /**
     * 所属软件名称
     */
    @TableField(exist = false)
    private String fromSoftName;

    /**
     * 更新日志
     */
    private String updLog;

    private Integer updTime;

    /**
     * 更新模式，0=可选，1=强制
     */
    private Integer updType;

    /**
     * 0=停用，1=正常
     */
    private Integer status;

    /**
     * 安装包原始文件名（来自 ma_version_file，非数据库字段）
     */
    @TableField(exist = false)
    private String fileName;

    /**
     * 安装包大小（字节）
     */
    @TableField(exist = false)
    private Long fileSize;

    /**
     * 安装包 SHA-256
     */
    @TableField(exist = false)
    private String fileSha256;

    /**
     * 安装包下载直链
     */
    @TableField(exist = false)
    private String downloadUrl;

    /**
     * 该软件下载是否需要终端用户登录
     */
    @TableField(exist = false)
    private Boolean needLogin;

    /**
     * 公开下载页地址
     */
    @TableField(exist = false)
    private String downloadPageUrl;

    /**
     * 下载次数（汇总统计）
     */
    @TableField(exist = false)
    private Long downloadCount;

    /**
     * 独立 IP 数（汇总统计）
     */
    @TableField(exist = false)
    private Long uniqueIpCount;

    /**
     * 最近下载时间戳（秒）
     */
    @TableField(exist = false)
    private Integer lastDownloadTime;


}

package cn.daenx.myauth.main.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;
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
@TableName("ma_config")
public class Config extends Model {

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Integer id;



    private String seoTitle;

    private String seoKeywords;

    private String seoDescription;

    /**
     * 开放接口key
     */
    private String openApiKey;

    private Integer selfRegisterStatus;

    private Integer selfChangeUserStatus;

    private Integer selfUseCkeyStatus;

    private Integer selfUnbindStatus;

    /**
     * 安装包本地存储目录
     */
    private String dlDir;

    /**
     * 安装包下载接口前缀
     */
    private String dlUrlPrefix;

    /**
     * 公开下载页站点根地址前缀
     */
    private String dlPageBase;

    /**
     * 登录下载票据有效期（秒）
     */
    private Integer dlTicketTtl;

    /**
     * 配置云存储模块总开关：0=关闭，1=开启
     */
    private Integer cloudEnabled;

    /**
     * 上传是否需管理员审核：0=免审，1=需审核
     */
    private Integer cloudUploadAudit;

    /**
     * 下载是否需管理员审核：0=免审，1=需审核
     */
    private Integer cloudDownloadAudit;

    /**
     * 配置云存储目录（与安装包目录隔离）
     */
    private String cloudDir;

    /**
     * 配置云分享链接前缀
     */
    private String cloudUrlPrefix;

    /**
     * 单文件大小上限（MB）
     */
    private Integer cloudMaxFileSizeMb;

    /**
     * 单用户存储配额（MB）
     */
    private Integer cloudUserQuotaMb;

    /**
     * 单用户每自然日下载流量上限（MB）
     */
    private Integer cloudDailyTrafficMb;

    /**
     * 单用户/单IP每小时请求次数上限
     */
    private Integer cloudRateLimitHour;

    /**
     * 配置云登录会话有效期（秒）
     */
    private Integer cloudSessionTtl;

    /**
     * 临时下载票据有效期（秒）
     */
    private Integer cloudTicketTtl;

    /**
     * 配置桶总开关：0=关闭，1=开启
     */
    private Integer bucketEnabled;

    /**
     * 配置桶登录会话有效期（秒）
     */
    private Integer bucketSessionTtl;

    /**
     * 配置桶每小时请求次数上限
     */
    private Integer bucketRateLimitHour;
}

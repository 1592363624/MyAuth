package cn.daenx.myauth.main.service;

import cn.daenx.myauth.util.AESUtils;
import com.alibaba.fastjson.JSONObject;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * 下载票据服务：终端用户登录下载 / SDK 已登录用户获取临时下载链接时签发的短期凭证。
 *
 * 票据为 AES 加密的 JSON（服务端全局 genKey），绑定软件ID、用户账号与过期时间，
 * 不落库、可无状态校验；下载接口校验票据归属软件与有效期，防止直链被外部分发盗刷。
 * 注意：票据放 URL 查询参数，属于短期凭证（默认 1 小时），过期需重新登录/申请。
 *
 * @author Shell
 */
@Slf4j
@Service
public class DownloadTicketService {

    @Value("${genKey}")
    private String genKey;

    @Resource
    private DownloadSettingsService downloadSettings;

    public static class Ticket {
        public int softId;
        public String user;
        public long expireTime;
    }

    public static class Issued {
        public String ticket;
        public long expireTime;

        public Issued(String ticket, long expireTime) {
            this.ticket = ticket;
            this.expireTime = expireTime;
        }
    }

    /** 签发下载票据（绑定软件ID与用户账号），有效期取系统设置（默认 3600 秒） */
    public Issued issue(int softId, String userAccount) {
        long expireTime = System.currentTimeMillis() / 1000L + downloadSettings.getTicketTtlSeconds();
        JSONObject payload = new JSONObject(true);
        payload.put("t", "dl");
        payload.put("f", softId);
        payload.put("u", userAccount == null ? "" : userAccount);
        payload.put("e", expireTime);
        String ticket = AESUtils.encrypt(payload.toJSONString(), genKey);
        return new Issued(ticket, expireTime);
    }

    /**
     * 校验票据，成功返回票据内容，无效/过期返回 null。
     */
    public Ticket verify(String ticket) {
        if (ticket == null || ticket.isEmpty()) {
            return null;
        }
        try {
            String json = AESUtils.decrypt(ticket, genKey);
            if (json == null || json.isEmpty()) {
                return null;
            }
            JSONObject payload = JSONObject.parseObject(json);
            if (payload == null || !"dl".equals(payload.getString("t"))) {
                return null;
            }
            long expireTime = payload.getLongValue("e");
            if (expireTime < System.currentTimeMillis() / 1000L) {
                return null;
            }
            Ticket t = new Ticket();
            t.softId = payload.getIntValue("f");
            t.user = payload.getString("u");
            t.expireTime = expireTime;
            return t;
        } catch (Exception e) {
            return null;
        }
    }
}

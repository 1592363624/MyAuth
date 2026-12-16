package cn.daenx.myauth.cloud;

import lombok.Getter;

/**
 * 配置云业务异常。code 与 HTTP 语义保持一致（401/403/404/429/500）。
 *
 * @author Shell
 */
@Getter
public class CloudException extends RuntimeException {

    private final int code;

    public CloudException(int code, String message) {
        super(message);
        this.code = code;
    }

    public CloudException(String message) {
        this(500, message);
    }

    public static CloudException unauthorized(String msg) {
        return new CloudException(401, msg);
    }

    public static CloudException forbidden(String msg) {
        return new CloudException(403, msg);
    }

    public static CloudException notFound(String msg) {
        return new CloudException(404, msg);
    }

    public static CloudException tooMany(String msg) {
        return new CloudException(429, msg);
    }
}

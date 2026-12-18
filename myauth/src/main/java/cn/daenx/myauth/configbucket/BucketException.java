package cn.daenx.myauth.configbucket;

/**
 * 配置桶业务异常，保留业务状态码。
 *
 * @author Shell
 */
public class BucketException extends RuntimeException {

    private final int code;

    public BucketException(int code, String message) {
        super(message);
        this.code = code;
    }

    public int getCode() {
        return code;
    }

    public static BucketException badRequest(String msg) {
        return new BucketException(400, msg);
    }

    public static BucketException unauthorized(String msg) {
        return new BucketException(401, msg);
    }

    public static BucketException forbidden(String msg) {
        return new BucketException(403, msg);
    }

    public static BucketException notFound(String msg) {
        return new BucketException(404, msg);
    }

    public static BucketException conflict(String msg) {
        return new BucketException(409, msg);
    }

    public static BucketException tooMany(String msg) {
        return new BucketException(429, msg);
    }
}

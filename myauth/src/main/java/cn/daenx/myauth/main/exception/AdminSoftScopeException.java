package cn.daenx.myauth.main.exception;

/**
 * 管理员软件范围越权异常。
 *
 * 非超管管理员只能操作自己被分配且角色允许的 software；
 * 越权操作统一抛此异常，由全局异常处理器转成可读的 Result 提示。
 */
public class AdminSoftScopeException extends RuntimeException {

    public AdminSoftScopeException(String message) {
        super(message);
    }
}

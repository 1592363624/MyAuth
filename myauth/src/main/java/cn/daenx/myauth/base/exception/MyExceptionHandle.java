package cn.daenx.myauth.base.exception;

import cn.daenx.myauth.base.vo.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

/**
 * 异常处理器
 * @author DaenMax
 */
@RestControllerAdvice
@Slf4j
public class MyExceptionHandle {

    /**
     * 处理自定义异常
     * @param e AbpException
     * @return Result
     */
    @ExceptionHandler(MyException.class)
    public Result<?> abpException(MyException e) {
        log.error(e.getMessage(), e);
        return Result.error(e.getMessage());
    }



    /**
     * 管理员软件范围越权：直接返回可读提示
     */
    @ExceptionHandler(cn.daenx.myauth.main.exception.AdminSoftScopeException.class)
    public Result<?> adminSoftScopeException(cn.daenx.myauth.main.exception.AdminSoftScopeException e) {
        log.info("管理员软件范围校验失败: {}", e.getMessage());
        return Result.error(e.getMessage());
    }

    /**
     * 配置云业务异常：保留业务状态码与提示
     */
    @ExceptionHandler(cn.daenx.myauth.cloud.CloudException.class)
    public Result<?> cloudException(cn.daenx.myauth.cloud.CloudException e) {
        log.info("配置云业务异常: code={}, msg={}", e.getCode(), e.getMessage());
        return Result.error(e.getCode(), e.getMessage());
    }

    /**
     * 配置桶业务异常：保留业务状态码与提示
     */
    @ExceptionHandler(cn.daenx.myauth.configbucket.BucketException.class)
    public Result<?> bucketException(cn.daenx.myauth.configbucket.BucketException e) {
        log.info("配置桶业务异常: code={}, msg={}", e.getCode(), e.getMessage());
        return Result.error(e.getCode(), e.getMessage());
    }

    /**
     * NotBlank异常处理
     * @param e MethodArgumentNotValidException
     * @return Result
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public Result<?> argumentException(MethodArgumentNotValidException e){
        log.error(e.getMessage(), e.getBindingResult().getAllErrors().get(0).getDefaultMessage());
        return Result.error("操作失败，" + e.getBindingResult().getAllErrors().get(0).getDefaultMessage());
    }

    /**
     * 入参格式错误导致的序列化失败
     * @param e HttpMessageNotReadableException
     * @return Result
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public Result<?> jsonParseException(HttpMessageNotReadableException e) {
        log.error("参数格式错误", e);
        return Result.error("参数格式错误");
    }

    /**
     * 请求参数不全
     * @param e MissingServletRequestParameterException
     * @return Result
     */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public Result<?> missingRequestParam(MissingServletRequestParameterException e) {
        log.error("请求参数不全", e);
        return Result.error("参数不全，请检查后重试");
    }

    /**
     * 请求模式错误
     * @param e HttpRequestMethodNotSupportedException
     * @return
     */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public Result<?> HttpRequestMethodNotSupportedException(HttpRequestMethodNotSupportedException e) {
        log.error("该接口不允许使用当前请求方式", e);
        return Result.error("该接口不允许使用当前请求方式");
    }

    /**
     * 空指针异常
     * @param e NullPointerException
     * @return
     */
    @ExceptionHandler(NullPointerException.class)
    public Result<?> NullPointerException(NullPointerException e) {
        log.error("内部错误：空指针异常", e);
        return Result.error("内部错误：空指针异常");
    }

    /**
     * 上传文件超过大小限制
     * @param e MaxUploadSizeExceededException
     * @return Result
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public Result<?> maxUploadSizeExceeded(MaxUploadSizeExceededException e) {
        log.error("上传文件超过大小限制", e);
        return Result.error("上传文件超过大小限制");
    }

    /**
     * 以上未处理的异常
     * @param e Exception
     * @return Result
     */
    @ExceptionHandler(Exception.class)
    public Result<?> handleException(Exception e){
        log.error("未处理的异常信息：", e);
        return Result.error("系统未知异常，请联系开发者");
    }

}

package cn.daenx.myauth.cloud;

import java.lang.annotation.*;

/**
 * 标记配置云公开接口（登录、分享直链、票据下载），跳过登录鉴权拦截器。
 *
 * @author Shell
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Inherited
public @interface CloudPublic {
}

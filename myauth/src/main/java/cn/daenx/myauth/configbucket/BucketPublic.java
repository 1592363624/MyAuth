package cn.daenx.myauth.configbucket;

import java.lang.annotation.*;

/**
 * 标注后跳过 /bucket/** 的登录鉴权（注册、登录、公开 Key 读取）。
 *
 * @author Shell
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Inherited
public @interface BucketPublic {
}

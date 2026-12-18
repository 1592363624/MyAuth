package cn.daenx.myauth.configbucket;

import cn.daenx.myauth.base.vo.Result;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;

/**
 * 配置桶统一鉴权拦截器（仅匹配 /bucket/**）。
 *
 * @author Shell
 */
@Slf4j
public class BucketAuthInterceptor implements HandlerInterceptor {

    @Resource
    private BucketAuthService authService;
    @Resource
    private BucketGuard guard;
    @Resource
    private ConfigBucketSchemaService schemaService;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        if (!(handler instanceof HandlerMethod method)) {
            return true;
        }
        if (method.getMethodAnnotation(BucketPublic.class) != null) {
            return true;
        }
        if (!schemaService.isReady()) {
            writeError(response, 500, "配置桶数据表缺失，请在 MyAuth 数据库执行 db/config_bucket_migration.sql 后重启服务");
            return false;
        }
        try {
            String token = firstNonBlank(request.getHeader("token"), request.getParameter("token"));
            BucketPrincipal principal = authService.authenticate(token);
            guard.checkRate(principal, request);
            request.setAttribute("bucket_principal", principal);
            return true;
        } catch (BucketException e) {
            writeError(response, e.getCode(), e.getMessage());
            return false;
        } catch (Exception e) {
            log.error("配置桶鉴权异常", e);
            writeError(response, 500, "鉴权服务异常");
            return false;
        }
    }

    private static String firstNonBlank(String a, String b) {
        return a != null && !a.trim().isEmpty() ? a : b;
    }

    private static void writeError(HttpServletResponse response, int code, String msg) throws IOException {
        response.setStatus(code);
        response.setHeader("Content-Type", "application/json; charset=utf-8");
        response.getWriter().write(Result.error(code, msg).toJsonString());
        response.getWriter().flush();
    }
}

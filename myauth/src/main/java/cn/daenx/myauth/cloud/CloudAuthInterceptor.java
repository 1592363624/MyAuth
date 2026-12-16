package cn.daenx.myauth.cloud;

import cn.daenx.myauth.base.vo.Result;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;

/**
 * 配置云统一鉴权拦截器（仅匹配 /cloud/**）。
 *
 * 职责：token 解析、登录态校验、软件/用户状态与封禁检查、访问频率限制，
 * 并把 CloudPrincipal 写入 request attribute "cloud_principal"。
 *
 * @author Shell
 */
@Slf4j
public class CloudAuthInterceptor implements HandlerInterceptor {

    @Resource
    private CloudAuthService authService;
    @Resource
    private CloudAccessGuard accessGuard;
    @Resource
    private CloudSchemaService schemaService;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        if (!(handler instanceof HandlerMethod method)) {
            return true;
        }
        if (method.getMethodAnnotation(CloudPublic.class) != null) {
            return true;
        }
        if (!schemaService.isFileSchemaReady()) {
            writeError(response, 500, "配置云数据表缺少新增字段（category/is_public/title/meta_json），" +
                    "请在 MyAuth 数据库执行 db/cloud_storage_migration.sql 后重启服务");
            return false;
        }
        try {
            String token = firstNonBlank(request.getHeader("token"), request.getParameter("token"));
            String skey = firstNonBlank(request.getHeader("skey"), request.getParameter("skey"));
            CloudPrincipal principal = authService.authenticate(token, skey, request);
            accessGuard.checkRate(principal, request);
            request.setAttribute("cloud_principal", principal);
            return true;
        } catch (CloudException e) {
            writeError(response, e.getCode(), e.getMessage());
            return false;
        } catch (Exception e) {
            log.error("配置云鉴权异常", e);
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

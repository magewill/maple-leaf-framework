package cn.maple.core.framework.web.interceptor;

import cn.hutool.core.lang.Dict;
import cn.hutool.core.text.CharSequenceUtil;
import cn.hutool.core.util.SystemPropsUtil;
import cn.hutool.http.HttpStatus;
import cn.hutool.json.JSONConfig;
import cn.hutool.json.JSONUtil;
import cn.maple.core.framework.constant.GXCommonConstant;
import cn.maple.core.framework.util.GXCommonUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * 部署环境一致性校验拦截器。
 *
 * <p>仅当 {@code verify.deploy.environment=true} 时启用：要求请求头 {@code DEPLOY_REQUEST_ENV}、
 * 系统属性 {@code DEPLOY_ENV} 与当前激活 Profile 三者一致，否则返回 HTTP 403 与 JSON 错误体并中止请求。</p>
 */
@Slf4j
@Component
public class GXVerifyDeployEnvironmentInterceptor extends GXAuthorizationInterceptor {
    @Override
    public boolean preHandle(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response, @NonNull Object handler) throws IOException {
        return verifyDeployEnvironmentConsistency(request, response);
    }

    private boolean verifyDeployEnvironmentConsistency(HttpServletRequest request, HttpServletResponse response) throws IOException {
        boolean verifyDeployEnvironmentValue = Boolean.TRUE.equals(
                GXCommonUtils.getEnvironmentValue("verify.deploy.environment", boolean.class, false));
        if (!verifyDeployEnvironmentValue) {
            return true;
        }
        String requestEnvValue = request.getHeader(GXCommonConstant.DEPLOY_REQUEST_ENV_HEADER_NAME);
        String deployEnvValue = SystemPropsUtil.get(GXCommonConstant.DEPLOY_ENV_HEADER_NAME);
        String currentActiveProfile = GXCommonUtils.getActiveProfile();
        if (!CharSequenceUtil.equals(requestEnvValue, deployEnvValue) || !CharSequenceUtil.equals(deployEnvValue, currentActiveProfile)) {
            log.warn("Deploy environment mismatch: requestEnv={}, deployEnv={}, activeProfile={}",
                    requestEnvValue, deployEnvValue, currentActiveProfile);
            Dict data = Dict.create().set("code", HttpStatus.HTTP_FORBIDDEN).set("msg", "Deploy environment mismatch").set("data", null);
            JSONConfig jsonConfig = new JSONConfig();
            jsonConfig.setIgnoreNullValue(false);
            response.setStatus(HttpStatus.HTTP_FORBIDDEN);
            response.setContentType("application/json;charset=UTF-8");
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.getWriter().write(JSONUtil.toJsonStr(data, jsonConfig));
            return false;
        }
        return true;
    }
}

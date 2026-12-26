package cn.maple.core.framework.web.interceptor;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.servlet.AsyncHandlerInterceptor;

/**
 * 授权拦截器基类。
 *
 * <p>默认放行所有请求（{@link #preHandle} 返回 {@code true}），子类按需覆写；框架
 * {@link cn.maple.core.framework.web.config.GXWebMvcConfigurer} 会收集容器中所有子类 Bean 并按顺序注册。</p>
 */
@Slf4j
public abstract class GXAuthorizationInterceptor implements AsyncHandlerInterceptor {
    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        log.debug("Default GXAuthorizationInterceptor allows request");
        return true;
    }
}

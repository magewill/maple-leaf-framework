package cn.maple.core.framework.web.interceptor;

import cn.maple.core.framework.util.GXTraceIdContextUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.NonNull;
import org.springframework.stereotype.Component;

/**
 * TraceId 响应头写出拦截器。
 *
 * <p>将请求属性 {@link GXTraceIdContextUtils#TRACE_ID_KEY} 或当前 MDC 中的 TraceId 写入同名响应头；
 * MDC 的初始化与清理由 {@link cn.maple.core.framework.filter.GXBaseRequestLoggingFilter} 负责。</p>
 */
@Component
public class GXTraceIdInterceptor extends GXAuthorizationInterceptor {
    @Override
    public boolean preHandle(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response, @NonNull Object handler) {
        Object requestId = request.getAttribute(GXTraceIdContextUtils.TRACE_ID_KEY);
        String traceId = requestId != null ? requestId.toString() : GXTraceIdContextUtils.getTraceId();
        response.setHeader(GXTraceIdContextUtils.TRACE_ID_KEY, traceId);
        return true;
    }
}

package cn.maple.core.framework.web.advice;

import cn.hutool.core.util.ObjectUtil;
import cn.hutool.json.JSONUtil;
import cn.maple.core.framework.service.GXRequestBodyAdviceService;
import cn.maple.core.framework.util.GXCommonUtils;
import cn.maple.core.framework.util.GXCurrentRequestContextUtils;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.MethodParameter;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdviceAdapter;

import java.io.IOException;
import java.lang.reflect.Type;

/**
 * 请求体处理增强。
 *
 * <p>委托 {@link GXRequestBodyAdviceService}（容器无该 Bean 时使用接口默认实现执行
 * {@code beforeRepair}/{@code verify}/{@code afterRepair}）；在 {@code afterBodyRead} 中把已反序列化的
 * 请求体序列化为 JSON 写入请求属性 {@code JSON_REQUEST_BODY}（仅在属性不存在时写入，
 * 供 {@link GXCurrentRequestContextUtils#getHttpParam(String, Class)} 读取）。序列化失败时跳过写入，
 * 不影响请求处理。{@code maple.framework.web.advice.capture-all-request-bodies=true} 时对所有请求体生效，
 * 否则仅对 {@code supports} 命中的请求生效。</p>
 */
@Slf4j
@RestControllerAdvice
public class GXRequestBodyAdvice extends RequestBodyAdviceAdapter {
    private static final String JSON_REQUEST_BODY_ATTRIBUTE = "JSON_REQUEST_BODY";

    private static final String CAPTURE_ALL_PROPERTY = "maple.framework.web.advice.capture-all-request-bodies";

    private static final GXRequestBodyAdviceService DEFAULT_SERVICE = new GXRequestBodyAdviceService() {
    };

    private final ObjectProvider<@NonNull GXRequestBodyAdviceService> requestBodyAdviceServiceProvider;
    private final boolean captureAllRequestBodies;

    public GXRequestBodyAdvice(ObjectProvider<@NonNull GXRequestBodyAdviceService> requestBodyAdviceServiceProvider) {
        this(requestBodyAdviceServiceProvider,
                Boolean.TRUE.equals(GXCommonUtils.getEnvironmentValue(CAPTURE_ALL_PROPERTY, boolean.class, false)));
    }

    @Autowired
    GXRequestBodyAdvice(ObjectProvider<@NonNull GXRequestBodyAdviceService> requestBodyAdviceServiceProvider, @NonNull Environment environment) {
        this(requestBodyAdviceServiceProvider,
                environment.getProperty(CAPTURE_ALL_PROPERTY, Boolean.class, false));
    }

    GXRequestBodyAdvice(ObjectProvider<@NonNull GXRequestBodyAdviceService> requestBodyAdviceServiceProvider, boolean captureAllRequestBodies) {
        this.requestBodyAdviceServiceProvider = requestBodyAdviceServiceProvider;
        this.captureAllRequestBodies = captureAllRequestBodies;
    }

    @Override
    public boolean supports(@NonNull MethodParameter methodParameter, @NonNull Type targetType, @NonNull Class<? extends HttpMessageConverter<?>> converterType) {
        if (isCaptureAllRequestBodies()) {
            return true;
        }
        return getRequestBodyAdviceService().supports(methodParameter, targetType, converterType);
    }

    @Override
    public @NonNull Object afterBodyRead(@NonNull Object body, @NonNull HttpInputMessage inputMessage, @NonNull MethodParameter parameter, @NonNull Type targetType, @NonNull Class<? extends HttpMessageConverter<?>> converterType) {
        storeJsonRequestBodyIfAbsent(body, inputMessage);
        return getRequestBodyAdviceService().afterBodyRead(body, inputMessage, parameter, targetType, converterType);
    }

    @Override
    public HttpInputMessage beforeBodyRead(@NonNull HttpInputMessage inputMessage, @NonNull MethodParameter parameter, @NonNull Type targetType, @NonNull Class<? extends HttpMessageConverter<?>> converterType) throws IOException {
        return getRequestBodyAdviceService().beforeBodyRead(inputMessage, parameter, targetType, converterType);
    }

    @Override
    public @Nullable Object handleEmptyBody(@Nullable Object body, @NonNull HttpInputMessage inputMessage, @NonNull MethodParameter parameter, @NonNull Type targetType, @NonNull Class<? extends HttpMessageConverter<?>> converterType) {
        return getRequestBodyAdviceService().handleEmptyBody(body, inputMessage, parameter, targetType, converterType);
    }

    private GXRequestBodyAdviceService getRequestBodyAdviceService() {
        GXRequestBodyAdviceService requestBodyAdviceService = requestBodyAdviceServiceProvider.getIfUnique();
        return ObjectUtil.defaultIfNull(requestBodyAdviceService, DEFAULT_SERVICE);
    }

    private boolean isCaptureAllRequestBodies() {
        return captureAllRequestBodies;
    }

    private void storeJsonRequestBodyIfAbsent(Object body, HttpInputMessage inputMessage) {
        HttpServletRequest request = getHttpServletRequest(inputMessage);
        if (request == null) {
            log.debug("No HTTP request context, skip storing JSON request body");
            return;
        }
        String jsonBody;
        try {
            jsonBody = JSONUtil.toJsonStr(body);
        } catch (RuntimeException | StackOverflowError e) {
            log.debug("Failed to serialize JSON request body, skip storing it: errorType={}", e.getClass().getName());
            return;
        }
        if (jsonBody == null || jsonBody.isEmpty()) {
            log.debug("JSON request body is empty, skip storing it");
            return;
        }
        setJsonRequestBodyIfAbsent(request, jsonBody);
        HttpServletRequest contextRequest = GXCurrentRequestContextUtils.getHttpServletRequest();
        if (contextRequest != null && contextRequest != request) {
            setJsonRequestBodyIfAbsent(contextRequest, jsonBody);
        }
    }

    private void setJsonRequestBodyIfAbsent(HttpServletRequest request, String jsonBody) {
        Object jsonRequestBody = request.getAttribute(JSON_REQUEST_BODY_ATTRIBUTE);
        if (ObjectUtil.isEmpty(jsonRequestBody)) {
            request.setAttribute(JSON_REQUEST_BODY_ATTRIBUTE, jsonBody);
        }
    }

    private @Nullable HttpServletRequest getHttpServletRequest(HttpInputMessage inputMessage) {
        if (inputMessage instanceof ServletServerHttpRequest servletServerHttpRequest) {
            return servletServerHttpRequest.getServletRequest();
        }
        return GXCurrentRequestContextUtils.getHttpServletRequest();
    }
}

package cn.maple.core.framework.web.advice;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.text.CharSequenceUtil;
import cn.hutool.core.util.ObjectUtil;
import cn.maple.core.framework.service.GXResponseBodyAdviceService;
import cn.maple.core.framework.util.GXAuthCodeUtils;
import cn.maple.core.framework.util.GXCommonUtils;
import lombok.extern.log4j.Log4j2;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.web.server.Cookie;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseCookie;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 响应体处理增强。
 *
 * <p>{@code supports}/{@code beforeBodyWrite} 委托 {@link GXResponseBodyAdviceService}（无该 Bean 时仅对
 * {@link cn.maple.core.framework.util.GXResultUtils} 返回值生效并原样返回响应体）。
 * 当 {@code cors.allow.credentials=true} 且配置了 {@code cors.cookie.virusId} 时，使用
 * {@code cors.cookie.secret}（无默认值，缺失或空白时跳过并告警一次）编码并下发会话级 {@code UserData}
 * Cookie；自定义 {@link GXResponseBodyAdviceService} 存在时由它的 {@code buildCookies} 接管 Cookie 构造。</p>
 */
@Log4j2
@RestControllerAdvice
public class GXResponseBodyAdvice implements ResponseBodyAdvice<Object> {
    private static final GXResponseBodyAdviceService DEFAULT_SERVICE = new GXResponseBodyAdviceService() {
    };

    private final ObjectProvider<GXResponseBodyAdviceService> responseBodyAdviceServiceProvider;

    private final AtomicBoolean missingCookieSecretLogged = new AtomicBoolean(false);

    public GXResponseBodyAdvice(ObjectProvider<GXResponseBodyAdviceService> responseBodyAdviceServiceProvider) {
        this.responseBodyAdviceServiceProvider = responseBodyAdviceServiceProvider;
    }

    @Override
    public boolean supports(MethodParameter returnType, Class<? extends HttpMessageConverter<?>> converterType) {
        return getResponseBodyAdviceService().supports(returnType, converterType);
    }

    @Override
    public @Nullable Object beforeBodyWrite(@Nullable Object body, MethodParameter returnType, MediaType selectedContentType,
                                            Class<? extends HttpMessageConverter<?>> selectedConverterType,
                                            ServerHttpRequest request, ServerHttpResponse response) {
        log.debug("Response body advice applied");
        GXResponseBodyAdviceService registeredService = responseBodyAdviceServiceProvider.getIfUnique();
        boolean allowCredentials = Boolean.TRUE.equals(GXCommonUtils.getEnvironmentValue("cors.allow.credentials", boolean.class, false));
        if (allowCredentials) {
            List<String> cookies = registeredService != null ? registeredService.buildCookies() : defaultBuildCookies();
            if (cookies != null) {
                cookies.forEach(cookie -> response.getHeaders().add(HttpHeaders.SET_COOKIE, cookie));
            }
        }
        GXResponseBodyAdviceService effectiveService = registeredService != null ? registeredService : DEFAULT_SERVICE;
        return effectiveService.beforeBodyWrite(body, returnType, selectedContentType,
                selectedConverterType, request, response);
    }

    private List<String> defaultBuildCookies() {
        String cookieVirusID = GXCommonUtils.getEnvironmentValue("cors.cookie.virusId", String.class);
        if (CharSequenceUtil.isBlank(cookieVirusID)) {
            return CollUtil.newArrayList();
        }
        String cookieSecret = GXCommonUtils.getEnvironmentValue("cors.cookie.secret", String.class);
        if (CharSequenceUtil.isBlank(cookieSecret)) {
            if (missingCookieSecretLogged.compareAndSet(false, true)) {
                log.warn("cors.cookie.secret is not configured; UserData cookie will not be issued");
            }
            return CollUtil.newArrayList();
        }
        boolean isSecure = Boolean.TRUE.equals(GXCommonUtils.getEnvironmentValue("cors.cookie.secure", boolean.class, false));
        int effectiveDuration = ObjectUtil.defaultIfNull(
                GXCommonUtils.getEnvironmentValue("cors.cookie.duration", Integer.class, 300), 300);
        String authCode = GXAuthCodeUtils.authCodeEncode(cookieVirusID, cookieSecret, effectiveDuration);
        if (CharSequenceUtil.isBlank(authCode)) {
            log.warn("Failed to encode UserData cookie payload; cookie will not be issued");
            return CollUtil.newArrayList();
        }
        ResponseCookie cookie = ResponseCookie.from("UserData", authCode)
                .maxAge(-1)
                .secure(isSecure)
                .httpOnly(true)
                .sameSite(Cookie.SameSite.LAX.attributeValue())
                .build();
        return CollUtil.newArrayList(cookie.toString());
    }

    private GXResponseBodyAdviceService getResponseBodyAdviceService() {
        GXResponseBodyAdviceService responseBodyAdviceService = responseBodyAdviceServiceProvider.getIfUnique();
        return ObjectUtil.defaultIfNull(responseBodyAdviceService, DEFAULT_SERVICE);
    }
}

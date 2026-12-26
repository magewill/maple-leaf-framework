package cn.maple.core.framework.web.interceptor;

import cn.hutool.core.lang.Dict;
import cn.hutool.core.text.CharSequenceUtil;
import cn.maple.core.framework.service.GXRenewalTokenService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * Token 无感刷新拦截器。
 *
 * <p>容器存在唯一 {@link GXRenewalTokenService} Bean 时，若其 {@code renewalToken()} 返回 {@code true}，
 * 则把 {@code renewalTokenHeaderValue} 的结果写入响应头 {@code Renewal-Token}；返回空白时使用标记值
 * {@link GXRenewalTokenService#RENEWAL_TOKEN_MARKER}。</p>
 */
@Component
@Slf4j
public class GXRenewalTokenInterceptor extends GXAuthorizationInterceptor {
    private static final String RENEWAL_TOKEN_HEADER = "Renewal-Token";

    private final ObjectProvider<GXRenewalTokenService> renewalTokenServiceProvider;

    public GXRenewalTokenInterceptor(ObjectProvider<GXRenewalTokenService> renewalTokenServiceProvider) {
        this.renewalTokenServiceProvider = renewalTokenServiceProvider;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        if (!super.preHandle(request, response, handler)) {
            return false;
        }
        GXRenewalTokenService renewalTokenService = renewalTokenServiceProvider.getIfUnique();
        if (renewalTokenService != null) {
            boolean shouldRenew = renewalTokenService.renewalToken();
            if (shouldRenew) {
                String renewalToken = renewalTokenService.renewalTokenHeaderValue(Dict.create());
                response.setHeader(RENEWAL_TOKEN_HEADER,
                        CharSequenceUtil.isBlank(renewalToken) ? GXRenewalTokenService.RENEWAL_TOKEN_MARKER : renewalToken);
            }
        }
        return true;
    }
}

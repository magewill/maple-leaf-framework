package cn.maple.core.framework.constant;

/**
 * {@code @GXHttpInvokerAuthToken} 的调用端类型取值；校验切面按忽略大小写匹配，
 * 取值不在列表内的注解不会触发令牌校验。
 */
public class GXHttpInvokerConstant {
    public static final String FEIGN_INVOKER = "feign";

    public static final String WEB_CLIENT_INVOKER = "webClient";

    private GXHttpInvokerConstant() {
    }
}

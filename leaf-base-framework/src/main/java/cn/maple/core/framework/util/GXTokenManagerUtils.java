package cn.maple.core.framework.util;

import cn.hutool.core.date.DateUtil;
import cn.hutool.core.lang.Dict;
import cn.hutool.core.text.CharSequenceUtil;
import cn.hutool.core.util.ObjectUtil;
import cn.hutool.json.JSONException;
import cn.hutool.json.JSONUtil;
import cn.maple.core.framework.constant.GXTokenConstant;
import cn.maple.core.framework.exception.GXBusinessException;
import cn.maple.core.framework.exception.GXTokenInvalidException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.util.ClassUtils;

/**
 * 用户/管理员 Token 的生成、解码与有效性校验工具。
 *
 * <p>生成 Token 要求 {@code expires > 0}（不支持永不过期 Token），密钥不可为空；解码复用
 * {@link GXAuthCodeUtils} 的过期时间与签名校验。{@link #verifyTokenEffectiveness()} 在 SSO 模块
 * 不存在时按可选依赖降级返回 {@code true}；SSO 模块存在但配置服务不可用或校验抛出异常时按失败关闭返回 {@code false}。</p>
 */
public class GXTokenManagerUtils {
    private static final Logger LOG = LoggerFactory.getLogger(GXTokenManagerUtils.class);

    private GXTokenManagerUtils() {
    }

    public static String generateManagerToken(Object userId, Dict param, String secretKey, int expires) {
        return generateToken(userId, param, secretKey, expires);
    }

    public static Dict decodeManagerToken(String source, String secretKey) {
        return decodeToken(source, secretKey);
    }

    public static String generateUserToken(Object userId, Dict param, String secretKey, int expires) {
        return generateToken(userId, param, secretKey, expires);
    }

    public static Dict decodeUserToken(String source, String secretKey) {
        return decodeToken(source, secretKey);
    }

    private static String generateToken(Object userId, Dict param, String secretKey, int expires) {
        if (ObjectUtil.isNull(param)) {
            throw new GXBusinessException("Token param must not be null");
        }
        if (CharSequenceUtil.isEmpty(param.getStr(GXTokenConstant.TOKEN_USER_NAME_FIELD_NAME))) {
            throw new GXBusinessException("Token param must include userName");
        }
        if (CharSequenceUtil.isEmpty(secretKey)) {
            throw new GXBusinessException("Token secret key must not be empty");
        }
        if (expires <= 0) {
            throw new GXBusinessException("Token expires must be greater than 0");
        }
        Dict tokenParam = Dict.create();
        tokenParam.putAll(param);
        tokenParam.putIfAbsent(GXTokenConstant.TOKEN_USER_ID_FIELD_NAME, userId);
        tokenParam.putIfAbsent(GXTokenConstant.LOGIN_AT_FIELD_NAME, DateUtil.currentSeconds());
        tokenParam.putIfAbsent("platform", GXTokenConstant.PLATFORM);
        return GXAuthCodeUtils.authCodeEncode(JSONUtil.toJsonStr(tokenParam), secretKey, expires);
    }

    private static Dict decodeToken(String source, String secretKey) {
        if (CharSequenceUtil.isEmpty(source)) {
            throw new GXTokenInvalidException("Token must not be empty");
        }
        if (CharSequenceUtil.isEmpty(secretKey)) {
            throw new GXTokenInvalidException("Token secret key must not be empty");
        }
        try {
            String s = GXAuthCodeUtils.authCodeDecode(source, secretKey);
            if (CharSequenceUtil.equalsIgnoreCase("{}", s)) {
                throw new GXTokenInvalidException("Invalid token identity");
            }
            if (!JSONUtil.isTypeJSONObject(s)) {
                throw new GXTokenInvalidException("Invalid token payload");
            }
            Dict decoded = JSONUtil.toBean(s, Dict.class);
            if (decoded == null || decoded.isEmpty()) {
                throw new GXTokenInvalidException("Invalid token payload");
            }
            return decoded;
        } catch (GXTokenInvalidException exception) {
            throw exception;
        } catch (JSONException exception) {
            LOG.error("Token decode JSON failed: errorType={}", exception.getClass().getName());
            throw new GXTokenInvalidException("Token decode failed");
        } catch (Exception e) {
            LOG.error("Token decode failed: errorType={}", e.getClass().getName());
            throw new GXTokenInvalidException("Token decode failed");
        }
    }

    /**
     * 校验 Token 有效性。
     *
     * <p>SSO 模块不在类路径时返回 {@code true}（可选模块降级）；SSO 模块存在但无法获取
     * 配置服务 Bean、调用校验失败或抛出异常时返回 {@code false}（失败关闭）。</p>
     */
    public static boolean verifyTokenEffectiveness() {
        final Class<?> tokenConfigServiceClass;
        try {
            tokenConfigServiceClass = resolveTokenConfigServiceClass();
        } catch (ClassNotFoundException e) {
            LOG.debug("leaf-base-sso module is unavailable, skip token verification");
            return true;
        } catch (LinkageError e) {
            LOG.error("Token config service linkage failed: type={}", e.getClass().getName());
            return false;
        }

        Object tokenConfigService = GXSpringContextUtils.getBean(tokenConfigServiceClass);
        if (ObjectUtil.isNull(tokenConfigService)) {
            LOG.warn("Token config service bean is unavailable, token verification failed");
            return false;
        }
        try {
            Object result = GXCommonUtils.reflectCallObjectMethod(tokenConfigService, "verifyTokenEffectiveness");
            return Boolean.TRUE.equals(result);
        } catch (Exception e) {
            LOG.error("Token verification failed: type={}", e.getClass().getName());
            return false;
        }
    }

    private static Class<?> resolveTokenConfigServiceClass() throws ClassNotFoundException {
        final String className = "cn.maple.sso.service.GXTokenConfigService";
        final ClassLoader classLoader = GXTokenManagerUtils.class.getClassLoader();
        try {
            return ClassUtils.forName(className, classLoader);
        } catch (ClassNotFoundException e) {
            final ClassLoader contextClassLoader = Thread.currentThread().getContextClassLoader();
            if (contextClassLoader != null && contextClassLoader != classLoader) {
                return ClassUtils.forName(className, contextClassLoader);
            }
            throw e;
        }
    }
}

package cn.maple.core.framework.service.impl;

import cn.hutool.core.text.CharSequenceUtil;
import cn.hutool.crypto.SecureUtil;
import cn.hutool.crypto.symmetric.AES;
import cn.maple.core.framework.exception.GXBusinessException;
import cn.maple.core.framework.service.GXSensitiveFieldDeEncryptService;
import cn.maple.core.framework.util.GXCommonUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.Objects;

@Slf4j
@Service
@Order
public class GXSensitiveFieldDeEncryptServiceImpl implements GXSensitiveFieldDeEncryptService {
    private static final String SENSITIVE_DATA_KEY_CONFIG = "common.sensitive.data.key";

    @Override
    public String encryptAlgorithm(String dataStr, String key, String... params) {
        if (Objects.isNull(dataStr)) {
            return null;
        }
        final AES aes = getAES(resolveKey(key));
        try {
            return aes.encryptBase64(dataStr);
        } catch (Exception e) {
            log.error("Sensitive data encryption failed, returning input unchanged. errorType={}",
                    e.getClass().getName(), e);
            return dataStr;
        }
    }

    @Override
    public String decryptAlgorithm(String dataStr, String key, String... params) {
        if (Objects.isNull(dataStr) || CharSequenceUtil.isBlank(dataStr)) {
            return dataStr;
        }
        final AES aes = getAES(resolveKey(key));
        try {
            return aes.decryptStr(dataStr);
        } catch (Exception e) {
            log.error("Sensitive data decryption failed, returning input unchanged. errorType={}",
                    e.getClass().getName(), e);
            return dataStr;
        }
    }

    /**
     * Resolves the AES key from the annotation attribute or the external configuration.
     *
     * <p>No default key is provided on purpose: a key shipped with the sources offers no
     * protection and cannot be rotated per environment. Deployments must configure
     * {@code common.sensitive.data.key} explicitly; a missing key fails fast instead of
     * silently producing data encrypted with a publicly known constant.</p>
     *
     * @param key key supplied by {@code @GXSensitiveField}, may be blank
     * @return non blank AES key
     * @throws GXBusinessException when neither the annotation nor the configuration supplies a key
     */
    private String resolveKey(String key) {
        if (CharSequenceUtil.isNotBlank(key)) {
            return key;
        }
        final String configuredKey = GXCommonUtils.getEnvironmentValue(SENSITIVE_DATA_KEY_CONFIG, String.class);
        if (CharSequenceUtil.isBlank(configuredKey)) {
            throw new GXBusinessException("Sensitive data key is not configured: " + SENSITIVE_DATA_KEY_CONFIG);
        }
        return configuredKey;
    }

    private AES getAES(String key) {
        Objects.requireNonNull(key, "Sensitive data key must not be null");
        return SecureUtil.aes(key.getBytes(StandardCharsets.UTF_8));
    }
}

package cn.maple.core.framework.util;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * 请求签名工具（{@code key=value&...&maple_sign_key=<key>} 排序拼接后取 MD5 大写十六进制）。
 *
 * <p>约定：</p>
 * <ul>
 *     <li>键按字典序排序；{@code sign} 字段与空白值不参与拼接；值会去除首尾空白（{@code key} 本身不裁剪，保持既有签名兼容）。</li>
 *     <li>MD5 仅用于兼容既有签名协议，不得用于新增的安全敏感场景。</li>
 *     <li>日志只记录参与签名的字段数量，不输出签名原文或密钥。</li>
 * </ul>
 */
public class GXSignatureUtils {
    private static final Logger logger = LoggerFactory.getLogger(GXSignatureUtils.class);

    private static final String SIGN_FIELD = "sign";

    private static final String SIGN_KEY_FIELD = "maple_sign_key";

    private GXSignatureUtils() {
    }

    public static String generateSignature(final Map<String, String> data, String key) {
        if (data == null || data.isEmpty()) {
            throw new IllegalArgumentException("Signing data must not be empty");
        }
        if (key == null || key.trim().isEmpty()) {
            throw new IllegalArgumentException("API key must not be blank");
        }

        String[] keyArray = data.keySet().stream().filter(Objects::nonNull).toArray(String[]::new);
        Arrays.sort(keyArray);
        StringBuilder sb = new StringBuilder();
        int signedFieldCount = 0;
        for (String k : keyArray) {
            if (SIGN_FIELD.equals(k)) {
                continue;
            }
            String value = data.get(k);
            if (value != null && !value.trim().isEmpty()) {
                sb.append(k).append('=').append(value.trim()).append('&');
                signedFieldCount++;
            }
        }
        sb.append(SIGN_KEY_FIELD).append('=').append(key);
        logger.debug("Generated signature for {} fields", signedFieldCount);
        return md5(sb.toString());
    }

    private static String md5(String data) {
        if (data == null || data.trim().isEmpty()) {
            throw new IllegalArgumentException("Data to hash must not be blank");
        }
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] array = md.digest(data.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(array.length * 2);
            for (byte item : array) {
                sb.append(Integer.toHexString((item & 0xFF) | 0x100), 1, 3);
            }
            return sb.toString().toUpperCase(Locale.ROOT);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("MD5 algorithm is not available", e);
        }
    }
}

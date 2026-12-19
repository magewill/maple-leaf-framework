package cn.maple.core.framework.util;

import cn.hutool.core.codec.Base64;
import cn.hutool.core.codec.Base64Decoder;
import cn.hutool.core.codec.Base64Encoder;
import cn.hutool.core.date.DateUtil;
import cn.hutool.core.text.CharSequenceUtil;
import cn.hutool.crypto.SecureUtil;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 认证码编解码工具（Discuz authcode 风格的对称可逆编码）。
 *
 * <p>编码结果由外层 URL-safe Base64（无 padding）包裹
 * {@code keyC(4) + Base64(RC4(expiry(10) + sign(16) + payload))}；密钥派生使用多段 MD5，
 * 签名使用截断为 16 位十六进制的 {@code md5(payload + keyB)}。RC4 + MD5 仅用于兼容既有令牌格式，
 * 不属于现代签名/加密算法，不得用于新增的强安全场景。</p>
 *
 * <p>约定：</p>
 * <ul>
 *     <li>{@code expiry} 单位为秒；{@code expiry <= 0} 表示永不过期（写入全零时间戳前缀）。</li>
 *     <li>解码失败（空输入、密钥为空、含非法字符、Base64/签名/过期校验不通过等）统一返回 {@code "{}"}；
 *     编码时空 {@code source} 或 {@code key} 也直接返回 {@code "{}"}。因此 {@code "{}"} 不能区分于失败，
 *     也不可作为有效载荷。</li>
 *     <li>已知边界：过期时间不参与签名（RC4 流密码可延展），{@code keyC} 仅 4 位；需要可靠过期保证的场景
 *     必须依赖服务端存储（如 SSO 缓存 TTL）或改用带版本的新格式。</li>
 *     <li>所有方法均为无状态静态方法，线程安全；类初始化不依赖日志框架，可在独立 main/测试环境中直接使用。</li>
 * </ul>
 */
public class GXAuthCodeUtils {
    private static final int KEY_PREFIX_LENGTH = 4;
    private static final int EXPIRY_LENGTH = 10;
    private static final int SIGN_LENGTH = 16;
    private static final int HEADER_LENGTH = EXPIRY_LENGTH + SIGN_LENGTH;
    private static final String NEVER_EXPIRES_PREFIX = "0000000000";
    private static final String EMPTY_RESULT = "{}";
    private static final char[] KEY_PREFIX_CHARS = {'a', 'b', 'c', 'd', 'e', 'f', 'g', 'h', 'j', 'k', 'l', 'm', 'n', 'o', 'p', 'q', 'r', 's', 't', 'u', 'v', 'w', 'x', 'y', 'z', '0', '1', '2', '3', '4', '5', '6', '7', '8', '9'};
    private static final Pattern ENCODED_TOKEN_PATTERN = Pattern.compile("[A-Za-z0-9+/=_-]+");
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private GXAuthCodeUtils() {
    }

    private static String cutString(String str, int startIndex, int length) {
        if (str == null || startIndex < 0 || length <= 0 || startIndex >= str.length()) {
            return "";
        }
        return str.substring(startIndex, Math.min(str.length(), startIndex + length));
    }

    private static String cutString(String str, int startIndex) {
        return cutString(str, startIndex, str.length());
    }

    public static boolean fileExists(String filename) {
        if (filename == null) {
            return false;
        }
        File f = new File(filename);
        return f.exists();
    }

    private static String md5(String str) {
        return SecureUtil.md5(str);
    }

    public static boolean strIsNullOrEmpty(String str) {
        return str == null || str.trim().equals("");
    }

    private static byte[] getKey(byte[] pass, int kLen) {
        byte[] mBox = new byte[kLen];
        for (int i = 0; i < kLen; i++) {
            mBox[i] = (byte) i;
        }
        int j = 0;
        for (int i = 0; i < kLen; i++) {
            j = (j + ((mBox[i] + 256) % 256) + (pass[i % pass.length] & 0xFF)) % kLen;
            byte temp = mBox[i];
            mBox[i] = mBox[j];
            mBox[j] = temp;
        }
        return mBox;
    }

    private static String randomString(int lens) {
        StringBuilder sCode = new StringBuilder(lens);
        for (int i = 0; i < lens; i++) {
            sCode.append(KEY_PREFIX_CHARS[SECURE_RANDOM.nextInt(KEY_PREFIX_CHARS.length)]);
        }
        return sCode.toString();
    }

    public static String authCodeEncode(String source, String key, int expiry) {
        String authCodeStr = authCode(source, key, GXAuthCodeMode.ENCODE, expiry);
        if (EMPTY_RESULT.equals(authCodeStr)) {
            return EMPTY_RESULT;
        }
        return Base64Encoder.encodeUrlSafe(authCodeStr.getBytes(StandardCharsets.UTF_8));
    }

    public static String authCodeEncode(String source, String key) {
        return authCodeEncode(source, key, 0);
    }

    public static String authCodeDecode(String source, String key) {
        try {
            if (CharSequenceUtil.isEmpty(source) || !ENCODED_TOKEN_PATTERN.matcher(source).matches()) {
                return EMPTY_RESULT;
            }
            String base64DecodeStr = Base64Decoder.decodeStr(source);
            return authCode(base64DecodeStr, key, GXAuthCodeMode.DECODE, 0);
        } catch (Exception e) {
            return EMPTY_RESULT;
        }
    }

    private static String authCode(String source, String key, GXAuthCodeMode operation, int expiry) {
        try {
            if (CharSequenceUtil.isEmpty(source) || CharSequenceUtil.isEmpty(key)) {
                return EMPTY_RESULT;
            }
            String keyA;
            String keyB;
            String keyC;
            String cryptKey;
            String result;

            key = md5(key);
            keyA = md5(cutString(key, 0, 16));
            keyB = md5(cutString(key, 16, 16));
            keyC = operation == GXAuthCodeMode.DECODE ? cutString(source, 0, KEY_PREFIX_LENGTH) : randomString(KEY_PREFIX_LENGTH);
            cryptKey = keyA + md5(keyA + keyC);

            if (operation == GXAuthCodeMode.DECODE) {
                if (source.length() <= KEY_PREFIX_LENGTH) {
                    return EMPTY_RESULT;
                }
                byte[] temp = Base64.decode(cutString(source, KEY_PREFIX_LENGTH).getBytes(StandardCharsets.UTF_8));
                result = new String(rc4(temp, cryptKey), StandardCharsets.UTF_8);
                String sign = cutString(result, EXPIRY_LENGTH, SIGN_LENGTH);
                String expectedSign = cutString(md5(cutString(result, HEADER_LENGTH) + keyB), 0, SIGN_LENGTH);
                if (!MessageDigest.isEqual(sign.getBytes(StandardCharsets.UTF_8), expectedSign.getBytes(StandardCharsets.UTF_8))) {
                    return EMPTY_RESULT;
                }
                String expiryPart = cutString(result, 0, EXPIRY_LENGTH);
                if (expiryPart.startsWith(NEVER_EXPIRES_PREFIX) || Long.parseLong(expiryPart) - DateUtil.currentSeconds() > 0) {
                    return cutString(result, HEADER_LENGTH);
                }
                return EMPTY_RESULT;
            } else {
                long expiryTime = expiry > 0 ? DateUtil.currentSeconds() + expiry : 0;
                source = String.format(Locale.ROOT, "%010d", expiryTime) + cutString(md5(source + keyB), 0, SIGN_LENGTH) + source;
                byte[] temp = rc4(source.getBytes(StandardCharsets.UTF_8), cryptKey);
                return keyC + Base64.encode(temp);
            }
        } catch (Exception e) {
            return EMPTY_RESULT;
        }
    }

    private static byte[] rc4(byte[] input, String pass) {
        if (input == null || pass == null) {
            return new byte[0];
        }
        byte[] output = new byte[input.length];
        byte[] mBox = getKey(pass.getBytes(StandardCharsets.UTF_8), 256);
        int i = 0;
        int j = 0;
        for (int offset = 0; offset < input.length; offset++) {
            i = (i + 1) % mBox.length;
            j = (j + ((mBox[i] + 256) % 256)) % mBox.length;
            byte temp = mBox[i];
            mBox[i] = mBox[j];
            mBox[j] = temp;
            byte a = input[offset];
            byte b = mBox[(toInt(mBox[i]) + toInt(mBox[j])) % mBox.length];
            output[offset] = (byte) ((int) a ^ toInt(b));
        }
        return output;
    }

    private static int toInt(byte b) {
        return (b + 256) % 256;
    }

    private enum GXAuthCodeMode {
        ENCODE, DECODE
    }
}

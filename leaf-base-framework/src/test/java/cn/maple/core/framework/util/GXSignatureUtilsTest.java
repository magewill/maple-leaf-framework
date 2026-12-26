package cn.maple.core.framework.util;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class GXSignatureUtilsTest {

    @Test
    void generateSignatureSortsFieldsSkipsSignAndBlankValues() throws Exception {
        Map<String, String> data = new LinkedHashMap<>();
        data.put("b", " 2 ");
        data.put("a", "1");
        data.put("sign", "ignored");
        data.put("empty", "   ");
        data.put(null, "ignored-null-key");

        String signature = GXSignatureUtils.generateSignature(data, "secret");

        assertEquals(expectedMd5("a=1&b=2&maple_sign_key=secret"), signature);
        assertEquals(32, signature.length());
        assertEquals(signature.toUpperCase(), signature);
    }

    @Test
    void generateSignatureDoesNotDependOnMapIterationOrder() {
        Map<String, String> first = new LinkedHashMap<>();
        first.put("a", "1");
        first.put("b", "2");
        Map<String, String> second = new LinkedHashMap<>();
        second.put("b", "2");
        second.put("a", "1");

        assertEquals(GXSignatureUtils.generateSignature(first, "secret"),
                GXSignatureUtils.generateSignature(second, "secret"));
    }

    @Test
    void generateSignatureUsesOriginalKeyWithoutTrimming() throws Exception {
        Map<String, String> data = Map.of("a", "1");

        assertEquals(expectedMd5("a=1&maple_sign_key= secret "),
                GXSignatureUtils.generateSignature(data, " secret "));
        assertNotEquals(GXSignatureUtils.generateSignature(data, "secret"),
                GXSignatureUtils.generateSignature(data, "other"));
    }

    @Test
    void generateSignatureRejectsInvalidArguments() {
        assertThrows(IllegalArgumentException.class, () -> GXSignatureUtils.generateSignature(null, "secret"));
        assertThrows(IllegalArgumentException.class, () -> GXSignatureUtils.generateSignature(Map.of(), "secret"));
        assertThrows(IllegalArgumentException.class, () -> GXSignatureUtils.generateSignature(Map.of("a", "1"), null));
        assertThrows(IllegalArgumentException.class, () -> GXSignatureUtils.generateSignature(Map.of("a", "1"), "  "));
    }

    private static String expectedMd5(String data) throws Exception {
        MessageDigest md = MessageDigest.getInstance("MD5");
        byte[] array = md.digest(data.getBytes(StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder();
        for (byte item : array) {
            sb.append(Integer.toHexString((item & 0xFF) | 0x100), 1, 3);
        }
        return sb.toString().toUpperCase();
    }
}

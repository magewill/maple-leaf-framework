package cn.maple.core.framework.service.impl;

import cn.maple.core.framework.exception.GXBusinessException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("GXSensitiveFieldDeEncryptServiceImpl")
class GXSensitiveFieldDeEncryptServiceImplTest {
    private static final String KEY = "1234567890123456";

    private final GXSensitiveFieldDeEncryptServiceImpl service = new GXSensitiveFieldDeEncryptServiceImpl();

    @Test
    @DisplayName("fails fast when no key is configured and the annotation supplies none")
    void shouldThrowWhenKeyIsMissing() {
        GXBusinessException exception = assertThrows(GXBusinessException.class,
                () -> service.encryptAlgorithm("13800000000", null));

        assertEquals("Sensitive data key is not configured: common.sensitive.data.key", exception.getMsg());
    }

    @Test
    @DisplayName("round trips a value with an explicit key")
    void shouldRoundTripWhenKeyIsSupplied() {
        String ciphertext = service.encryptAlgorithm("13800000000", KEY);

        assertTrue(ciphertext.length() > 0);
        assertEquals("13800000000", service.decryptAlgorithm(ciphertext, KEY));
    }

    @Test
    @DisplayName("returns the input unchanged when the ciphertext cannot be decrypted")
    void shouldReturnInputWhenCiphertextIsInvalid() {
        assertEquals("not-a-valid-ciphertext", service.decryptAlgorithm("not-a-valid-ciphertext", KEY));
    }

    @Test
    @DisplayName("returns null and blank inputs unchanged")
    void shouldReturnBlankInputWithoutResolvingKey() {
        assertNull(service.encryptAlgorithm(null, null));
        assertEquals("", service.decryptAlgorithm("", null));
    }
}

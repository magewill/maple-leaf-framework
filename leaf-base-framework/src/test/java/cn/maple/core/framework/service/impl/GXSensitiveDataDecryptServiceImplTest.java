package cn.maple.core.framework.service.impl;

import cn.maple.core.framework.annotation.GXSensitiveData;
import cn.maple.core.framework.annotation.GXSensitiveField;
import cn.maple.core.framework.service.GXSensitiveFieldDeEncryptService;
import cn.maple.core.framework.util.GXSpringContextUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DisplayName("GXSensitiveDataDecryptServiceImpl")
class GXSensitiveDataDecryptServiceImplTest {
    private static final String KEY = "1234567890123456";

    @Test
    @DisplayName("default annotation decrypts fields through the interface decryptAlgorithm method")
    void shouldDecryptFieldWithDefaultAnnotationMethodName() {
        GXSensitiveFieldDeEncryptServiceImpl deEncryptService = new GXSensitiveFieldDeEncryptServiceImpl();
        String ciphertext = deEncryptService.encryptAlgorithm("13800000000", KEY);
        SensitiveDto dto = new SensitiveDto();
        dto.phone = ciphertext;
        GXSensitiveDataDecryptServiceImpl decryptService = new GXSensitiveDataDecryptServiceImpl();

        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class)) {
            springContext.when(() -> GXSpringContextUtils.getBean(GXSensitiveFieldDeEncryptService.class))
                    .thenReturn(deEncryptService);

            decryptService.decrypt(dto);
        }

        assertEquals("13800000000", dto.phone);
    }

    @GXSensitiveData
    static class SensitiveDto {
        @GXSensitiveField(deEncryptKey = KEY)
        String phone;
    }
}

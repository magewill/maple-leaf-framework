package cn.maple.core.framework.handler;

import cn.hutool.core.lang.Dict;
import cn.hutool.http.HttpStatus;
import cn.maple.core.framework.exception.GXBeanValidateException;
import cn.maple.core.framework.exception.GXBusinessException;
import cn.maple.core.framework.exception.GXConciseBusinessException;
import cn.maple.core.framework.util.GXResultUtils;
import jakarta.validation.ValidationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.multipart.MultipartException;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("GXExceptionHandler")
class GXExceptionHandlerTest {
    private final GXExceptionHandler handler = new GXExceptionHandler();

    @Test
    @DisplayName("does not expose the container message of a multipart failure")
    void shouldHideContainerMessageWhenMultipartFails() {
        MultipartException exception = new MultipartException(
                "upload failed", new IllegalStateException("/srv/internal/upload-dir is not writable"));

        GXResultUtils<String> result = handler.handleMultipartException(exception, null);

        assertEquals(HttpStatus.HTTP_INTERNAL_ERROR, result.getCode());
        assertEquals("文件上传处理失败", result.getMsg());
        assertFalse(result.getMsg().contains("/srv/internal"));
    }

    @Test
    @DisplayName("does not expose the cause message of a validation failure")
    void shouldHideCauseMessageWhenValidationFails() {
        ValidationException exception = new ValidationException(
                new IllegalStateException("HV000030: No validator could be found for constraint 'x'"));

        GXResultUtils<Map<String, Object>> result = handler.handleValidationException(exception);

        assertNotNull(result.getData());
        assertFalse(result.getData().containsKey("msg"));
        assertTrue(result.getData().isEmpty());
    }

    @Test
    @DisplayName("preserves business payload when validation exception wraps a business exception")
    void shouldPreserveBusinessPayloadWhenValidationExceptionWrapsBusinessException() {
        GXBusinessException businessException = new GXBusinessException(
                "业务失败", 422, Dict.create().set("field", "id"));

        GXResultUtils<Map<String, Object>> result = handler.handleValidationException(
                new ValidationException("HV000028: Unexpected exception during isValid call.", businessException));

        assertEquals(422, result.getCode());
        assertEquals("业务失败", result.getMsg());
        assertEquals("id", result.getData().get("field"));
    }

    @Test
    @DisplayName("preserves business payload when validation exception wraps a nested business exception")
    void shouldPreserveBusinessPayloadWhenValidationExceptionWrapsNestedBusinessException() {
        GXBusinessException businessException = new GXBusinessException(
                "嵌套业务失败", 409, Dict.create().set("field", "name"));

        GXResultUtils<Map<String, Object>> result = handler.handleValidationException(
                new ValidationException("outer", new ValidationException("inner", businessException)));

        assertEquals(409, result.getCode());
        assertEquals("嵌套业务失败", result.getMsg());
        assertEquals("name", result.getData().get("field"));
    }

    @Test
    @DisplayName("preserves bean validation payload when validation exception wraps it")
    void shouldPreserveBeanValidatePayloadWhenValidationExceptionWrapsBeanValidateException() {
        GXBeanValidateException beanValidateException = new GXBeanValidateException(
                "字段校验失败", 400, Dict.create().set("username", "必填"));

        GXResultUtils<Map<String, Object>> result = handler.handleValidationException(
                new ValidationException("HV000028: Unexpected exception during isValid call.", beanValidateException));

        assertEquals(400, result.getCode());
        assertEquals("字段校验失败", result.getMsg());
        assertEquals("必填", result.getData().get("username"));
    }

    @Test
    @DisplayName("preserves concise business payload when validation exception wraps it")
    void shouldPreserveConcisePayloadWhenValidationExceptionWrapsConciseBusinessException() {
        GXConciseBusinessException conciseException = new GXConciseBusinessException(
                "简洁业务失败", 409, Dict.create().set("key", "value"));

        GXResultUtils<Map<String, Object>> result = handler.handleValidationException(
                new ValidationException("HV000028: Unexpected exception during isValid call.", conciseException));

        assertEquals(409, result.getCode());
        assertEquals("简洁业务失败", result.getMsg());
        assertEquals("value", result.getData().get("key"));
    }

    @Test
    @DisplayName("keeps the business code and message of a business exception")
    void shouldKeepBusinessPayloadWhenBusinessExceptionIsHandled() {
        GXBusinessException exception = new GXBusinessException("参数错误", 400, Dict.create().set("field", "id"));

        GXResultUtils<Dict> result = handler.handleBusinessException(exception);

        assertEquals(400, result.getCode());
        assertEquals("参数错误", result.getMsg());
        assertEquals("id", result.getData().get("field"));
    }

    @Test
    @DisplayName("returns a generic message for unexpected exceptions")
    void shouldReturnGenericMessageWhenUnexpectedExceptionIsHandled() {
        GXResultUtils<Dict> result = handler.handleException(new IllegalStateException("db url=jdbc:mysql://internal"));

        assertEquals(HttpStatus.HTTP_INTERNAL_ERROR, result.getCode());
        assertEquals("系统内部错误", result.getMsg());
        assertFalse(result.getMsg().contains("jdbc"));
    }
}

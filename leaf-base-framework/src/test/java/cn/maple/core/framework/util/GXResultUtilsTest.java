package cn.maple.core.framework.util;

import cn.hutool.core.lang.Dict;
import cn.hutool.http.HttpStatus;
import cn.maple.core.framework.code.GXBusinessResultStatusCode;
import cn.maple.core.framework.code.GXDefaultResultStatusCode;
import cn.maple.core.framework.code.GXResultStatusCode;
import cn.maple.core.framework.exception.GXBusinessException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class GXResultUtilsTest {
    @Test
    void okBuildsDefaultAndCustomResult() {
        GXResultUtils<Object> defaultResult = GXResultUtils.ok();
        GXResultUtils<String> dataResult = GXResultUtils.ok("created", "payload");
        GXResultUtils<Object> enumResult = GXResultUtils.ok(GXDefaultResultStatusCode.OK);

        assertEquals(HttpStatus.HTTP_OK, defaultResult.getCode());
        assertEquals("success", defaultResult.getMsg());
        assertNull(defaultResult.getData());
        assertEquals(HttpStatus.HTTP_OK, dataResult.getCode());
        assertEquals("created", dataResult.getMsg());
        assertEquals("payload", dataResult.getData());
        assertEquals(GXDefaultResultStatusCode.OK.getMsg(), enumResult.getMsg());
    }

    @Test
    void errorBuildsDefaultThrowableAndBusinessResults() {
        GXResultUtils<Object> defaultResult = GXResultUtils.error();
        GXResultUtils<Object> throwableResult = GXResultUtils.error(499, new IllegalStateException("boom"));
        GXResultUtils<Object> businessResult = GXResultUtils.error(new GXBusinessException("bad", 488));
        GXResultUtils<Object> businessDataResult = GXResultUtils.error(489,
                new GXBusinessException("biz", 488, Dict.create().set("field", "value")));

        assertEquals(HttpStatus.HTTP_INTERNAL_ERROR, defaultResult.getCode());
        assertEquals("未知异常，请联系管理员", defaultResult.getMsg());
        assertEquals(499, throwableResult.getCode());
        assertEquals("fail", throwableResult.getMsg());
        assertEquals(488, businessResult.getCode());
        assertEquals("bad", businessResult.getMsg());
        assertEquals(489, businessDataResult.getCode());
        assertEquals("biz", businessDataResult.getMsg());
        assertEquals("value", ((Dict) businessDataResult.getData()).getStr("field"));
    }

    @Test
    void statusCodeOverloadsAcceptAnyResultCode() {
        GXResultUtils<Object> okBusiness = GXResultUtils.ok(GXBusinessResultStatusCode.APPROVE);
        GXResultUtils<Object> errorBusiness = GXResultUtils.error(GXBusinessResultStatusCode.DECLINE, "payload");
        GXResultStatusCode custom = new GXResultStatusCode() {
            @Override
            public int getCode() {
                return 499;
            }

            @Override
            public String getMsg() {
                return "custom";
            }
        };
        GXResultUtils<Object> okCustom = GXResultUtils.ok(custom);
        GXResultUtils<Object> errorCustom = GXResultUtils.error(custom, "detail");

        assertEquals(GXBusinessResultStatusCode.APPROVE.getCode(), okBusiness.getCode());
        assertEquals(GXBusinessResultStatusCode.APPROVE.getMsg(), okBusiness.getMsg());
        assertNull(okBusiness.getData());
        assertEquals(GXBusinessResultStatusCode.DECLINE.getCode(), errorBusiness.getCode());
        assertEquals(GXBusinessResultStatusCode.DECLINE.getMsg(), errorBusiness.getMsg());
        assertEquals("payload", errorBusiness.getData());
        assertEquals(499, okCustom.getCode());
        assertEquals("custom", okCustom.getMsg());
        assertNull(okCustom.getData());
        assertEquals(499, errorCustom.getCode());
        assertEquals("custom", errorCustom.getMsg());
        assertEquals("detail", errorCustom.getData());
    }

    @Test
    void nullGenericStatusCodeFallsBackToDefaults() {
        GXResultUtils<String> okCode = GXResultUtils.ok((GXResultStatusCode) null, "payload");
        GXResultUtils<Object> errorCode = GXResultUtils.error((GXResultStatusCode) null);
        GXResultUtils<Object> errorData = GXResultUtils.error((GXResultStatusCode) null, "payload");

        assertEquals(HttpStatus.HTTP_OK, okCode.getCode());
        assertEquals("success", okCode.getMsg());
        assertEquals("payload", okCode.getData());
        assertEquals(HttpStatus.HTTP_INTERNAL_ERROR, errorCode.getCode());
        assertEquals("未知异常，请联系管理员", errorCode.getMsg());
        assertEquals(HttpStatus.HTTP_INTERNAL_ERROR, errorData.getCode());
        assertEquals("fail", errorData.getMsg());
        assertEquals("payload", errorData.getData());
    }

    @Test
    void nullInputsUseCompatibleFallbackResults() {
        GXResultUtils<String> okCode = GXResultUtils.ok((GXDefaultResultStatusCode) null, "payload");
        GXResultUtils<Object> errorCode = GXResultUtils.error((GXDefaultResultStatusCode) null);
        GXResultUtils<Object> throwable = GXResultUtils.error(500, (Throwable) null);
        GXResultUtils<Object> business = GXResultUtils.error((GXBusinessException) null);

        assertEquals(HttpStatus.HTTP_OK, okCode.getCode());
        assertEquals("payload", okCode.getData());
        assertEquals(HttpStatus.HTTP_INTERNAL_ERROR, errorCode.getCode());
        assertEquals("fail", throwable.getMsg());
        assertEquals(HttpStatus.HTTP_INTERNAL_ERROR, business.getCode());
    }
}

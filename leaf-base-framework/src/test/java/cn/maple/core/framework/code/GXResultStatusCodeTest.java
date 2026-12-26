package cn.maple.core.framework.code;

import cn.hutool.core.lang.Dict;
import cn.hutool.http.HttpStatus;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GXResultStatusCodeTest {
    @Test
    void defaultCodesExposeValidMessagesAndUniqueNonSuccessCodes() {
        GXDefaultResultStatusCode[] values = GXDefaultResultStatusCode.values();
        assertValidMessages(values);
        assertUniqueCodes(values, Set.of(GXDefaultResultStatusCode.OK, GXDefaultResultStatusCode.SMS_SEND_SUCCESS));

        assertEquals(HttpStatus.HTTP_OK, GXDefaultResultStatusCode.SMS_SEND_SUCCESS.getCode());
        assertEquals(0x590, GXDefaultResultStatusCode.SMS_SEND_FAILURE.getCode());
        assertNotEquals(HttpStatus.HTTP_OK, GXDefaultResultStatusCode.SMS_SEND_FAILURE.getCode());
        assertNotEquals(GXDefaultResultStatusCode.OK.getCode(), GXDefaultResultStatusCode.SMS_SEND_FAILURE.getCode());
        assertNotEquals(GXDefaultResultStatusCode.SMS_SEND_SUCCESS.getCode(), GXDefaultResultStatusCode.SMS_SEND_FAILURE.getCode());
    }

    @Test
    void businessCodesExposeMessagesDescriptionsAndUniqueCodes() {
        GXBusinessResultStatusCode[] values = GXBusinessResultStatusCode.values();
        assertValidMessages(values);
        assertUniqueCodes(values, Set.of());
        for (GXBusinessResultStatusCode value : values) {
            assertNotNull(value.getDesc(), "desc must not be null: " + value);
            assertFalse(value.getDesc().isBlank(), "desc must not be blank: " + value);
        }
    }

    @Test
    void extraDataDefaultsAreEmptyAndIndependentPerCall() {
        Dict first = GXDefaultResultStatusCode.OK.getExtraData();
        Dict second = GXDefaultResultStatusCode.OK.getExtraData();
        assertNotNull(first);
        assertNotNull(second);
        assertTrue(first.isEmpty());
        assertTrue(second.isEmpty());
        assertNotSame(first, second);

        first.set("key", "value");
        assertTrue(GXDefaultResultStatusCode.OK.getExtraData().isEmpty());

        Dict businessFirst = GXBusinessResultStatusCode.NORMAL.getExtraData();
        Dict businessSecond = GXBusinessResultStatusCode.NORMAL.getExtraData();
        assertTrue(businessFirst.isEmpty());
        assertTrue(businessSecond.isEmpty());
        assertNotSame(businessFirst, businessSecond);
    }

    private static void assertValidMessages(GXResultStatusCode[] values) {
        for (GXResultStatusCode value : values) {
            assertNotNull(value.getMsg(), "msg must not be null: " + value);
            assertFalse(value.getMsg().isBlank(), "msg must not be blank: " + value);
            assertTrue(value.getCode() >= 0, "code must be non-negative: " + value);
        }
    }

    private static void assertUniqueCodes(GXResultStatusCode[] values, Set<GXResultStatusCode> allowedDuplicateAliases) {
        Map<Integer, List<GXResultStatusCode>> byCode = Stream.of(values)
                .collect(Collectors.groupingBy(GXResultStatusCode::getCode));
        for (Map.Entry<Integer, List<GXResultStatusCode>> entry : byCode.entrySet()) {
            List<GXResultStatusCode> codeValues = entry.getValue();
            if (codeValues.size() > 1) {
                boolean allowedSuccessAliases = entry.getKey() == HttpStatus.HTTP_OK
                        && codeValues.containsAll(allowedDuplicateAliases)
                        && allowedDuplicateAliases.containsAll(codeValues);
                assertTrue(allowedSuccessAliases, "unexpected duplicate status code " + entry.getKey() + ": " + codeValues);
            }
        }
    }
}

package cn.maple.extension;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InvalidObjectException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GXExtensionCoordinateTest {
    @Test
    void classAndStringCoordinatesAreEqualWhenNamesMatch() {
        GXBizScenario bizScenario = GXBizScenario.valueOf("biz", "useCase", "scenario");

        GXExtensionCoordinate classCoordinate = GXExtensionCoordinate.valueOf(CoordinateTestExtPoint.class, bizScenario);
        GXExtensionCoordinate stringCoordinate = GXExtensionCoordinate.valueOf(
                CoordinateTestExtPoint.class.getName(), bizScenario.getUniqueIdentity());

        assertEquals(classCoordinate, stringCoordinate);
        assertEquals(classCoordinate.hashCode(), stringCoordinate.hashCode());
    }

    @Test
    void rejectsStringCoordinateWithInvalidIdentityFormat() {
        assertThrows(IllegalArgumentException.class, () -> GXExtensionCoordinate.valueOf("ext", "biz.useCase"));
        assertThrows(IllegalArgumentException.class, () -> GXExtensionCoordinate.valueOf("ext", "biz.useCase.scenario.extra"));
        assertThrows(IllegalArgumentException.class, () -> GXExtensionCoordinate.valueOf("ext", "biz..scenario"));
    }

    @Test
    void invalidIdentityDiagnosticsMatchScenarioFactory() {
        IllegalArgumentException fromScenario = assertThrows(IllegalArgumentException.class,
                () -> GXBizScenario.fromUniqueIdentity("biz..scenario"));
        IllegalArgumentException fromCoordinate = assertThrows(IllegalArgumentException.class,
                () -> GXExtensionCoordinate.valueOf("ext", "biz..scenario"));

        assertEquals(fromScenario.getMessage(), fromCoordinate.getMessage());

        IllegalArgumentException wrongSegments = assertThrows(IllegalArgumentException.class,
                () -> GXExtensionCoordinate.valueOf("ext", "biz.useCase"));
        assertTrue(wrongSegments.getMessage().contains("actual=2"));
    }

    @Test
    void stringCoordinateExposesNullableTypeAndScenario() {
        GXExtensionCoordinate coordinate = GXExtensionCoordinate.valueOf("ext", "biz.useCase.scenario");

        assertNull(coordinate.getExtensionPointClass());
        assertNull(coordinate.getBizScenario());
    }

    @Test
    void rejectsBlankCoordinateParts() {
        assertThrows(IllegalArgumentException.class, () -> GXExtensionCoordinate.valueOf("", "biz.use.scenario"));
        assertThrows(IllegalArgumentException.class, () -> GXExtensionCoordinate.valueOf("  ", "biz.use.scenario"));
        assertThrows(NullPointerException.class, () -> GXExtensionCoordinate.valueOf(CoordinateTestExtPoint.class, null));
    }

    @Test
    void rejectsStringCoordinateWithWhitespaceOnlySegment() {
        assertThrows(IllegalArgumentException.class, () -> GXExtensionCoordinate.valueOf("ext", " .useCase.scenario"));
        assertThrows(IllegalArgumentException.class, () -> GXExtensionCoordinate.valueOf("ext", "biz. .scenario"));
        assertThrows(IllegalArgumentException.class, () -> GXExtensionCoordinate.valueOf("ext", "biz.useCase. "));
    }

    @Test
    void whitespaceSegmentDiagnosticsMatchScenarioFactory() {
        IllegalArgumentException fromScenario = assertThrows(IllegalArgumentException.class,
                () -> GXBizScenario.fromUniqueIdentity("biz. .scenario"));
        IllegalArgumentException fromCoordinate = assertThrows(IllegalArgumentException.class,
                () -> GXExtensionCoordinate.valueOf("ext", "biz. .scenario"));

        assertEquals(fromScenario.getMessage(), fromCoordinate.getMessage());
    }

    @Test
    void invalidStringCoordinateDiagnosticsAreAsciiSafe() {
        IllegalArgumentException blankSegment = assertThrows(IllegalArgumentException.class,
                () -> GXExtensionCoordinate.valueOf("扩展", "订单. .场景"));
        assertTrue(blankSegment.getMessage().contains("segment[2]"));
        assertTrue(blankSegment.getMessage().contains("actual=3"));
        assertTrue(blankSegment.getMessage().contains("\\u"));
        assertTrue(blankSegment.getMessage().chars().allMatch(character -> character < 128));

        IllegalArgumentException wrongSegments = assertThrows(IllegalArgumentException.class,
                () -> GXExtensionCoordinate.valueOf("扩展", "订单.场景"));
        assertTrue(wrongSegments.getMessage().contains("actual=2"));
        assertTrue(wrongSegments.getMessage().contains("\\u"));
        assertTrue(wrongSegments.getMessage().chars().allMatch(character -> character < 128));
    }

    @Test
    void rejectsInvalidClassCoordinateTypes() {
        GXBizScenario bizScenario = GXBizScenario.valueOf("biz");

        assertThrows(IllegalArgumentException.class, () -> GXExtensionCoordinate.valueOf(String.class, bizScenario));
        assertThrows(IllegalArgumentException.class, () -> GXExtensionCoordinate.valueOf(NotExtensionPoint.class, bizScenario));
        assertThrows(IllegalArgumentException.class, () -> GXExtensionCoordinate.valueOf(GXExtensionPoint.class, bizScenario));
    }

    @Test
    void hashCodeIsStableAndMatchesStringCoordinate() {
        GXBizScenario bizScenario = GXBizScenario.valueOf("biz", "useCase", "scenario");
        GXExtensionCoordinate coordinate = GXExtensionCoordinate.valueOf(CoordinateTestExtPoint.class, bizScenario);
        GXExtensionCoordinate sameCoordinate = GXExtensionCoordinate.valueOf(
                CoordinateTestExtPoint.class.getName(), bizScenario.getUniqueIdentity());

        assertEquals(coordinate.hashCode(), coordinate.hashCode());
        assertEquals(coordinate.hashCode(), sameCoordinate.hashCode());
    }

    @Test
    void serializationRoundTripPreservesCoordinateSemantics() throws Exception {
        GXBizScenario scenario = GXBizScenario.valueOf("biz", "useCase", "scenario");
        GXExtensionCoordinate typed = GXExtensionCoordinate.valueOf(CoordinateTestExtPoint.class, scenario);
        GXExtensionCoordinate string = GXExtensionCoordinate.valueOf(
                CoordinateTestExtPoint.class.getName(), scenario.getUniqueIdentity());

        GXExtensionCoordinate restoredTyped = deserialize(serialize(typed));
        GXExtensionCoordinate restoredString = deserialize(serialize(string));

        assertEquals(typed, restoredTyped);
        assertEquals(typed.hashCode(), restoredTyped.hashCode());
        assertEquals(typed.getBizScenario(), restoredTyped.getBizScenario());
        assertEquals(typed.getExtensionPointClass(), restoredTyped.getExtensionPointClass());
        assertEquals(string, restoredString);
        assertEquals(string.hashCode(), restoredString.hashCode());
        assertNull(restoredString.getBizScenario());
        assertNull(restoredString.getExtensionPointClass());
    }

    @Test
    void deserializationRejectsTamperedCoordinateIdentity() throws Exception {
        byte[] bytes = serialize(GXExtensionCoordinate.valueOf("extPointProbe",
                GXBizScenario.valueOf("coordBizId", "useCase", "scenario").getUniqueIdentity()));
        byte[] tampered = replaceAscii(bytes, "coordBizId", "coord.BizI");

        assertThrows(InvalidObjectException.class, () -> deserialize(tampered));
    }

    private byte[] serialize(GXExtensionCoordinate coordinate) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (ObjectOutputStream stream = new ObjectOutputStream(output)) {
            stream.writeObject(coordinate);
        }
        return output.toByteArray();
    }

    private GXExtensionCoordinate deserialize(byte[] bytes) throws IOException, ClassNotFoundException {
        try (ObjectInputStream input = new ObjectInputStream(new ByteArrayInputStream(bytes))) {
            return (GXExtensionCoordinate) input.readObject();
        }
    }

    private byte[] replaceAscii(byte[] source, String target, String replacement) {
        byte[] targetBytes = target.getBytes(StandardCharsets.US_ASCII);
        byte[] replacementBytes = replacement.getBytes(StandardCharsets.US_ASCII);
        if (targetBytes.length != replacementBytes.length) {
            throw new IllegalArgumentException("Replacement length must match target length");
        }
        byte[] result = source.clone();
        for (int index = 0; index <= result.length - targetBytes.length; index++) {
            boolean matched = true;
            for (int offset = 0; offset < targetBytes.length; offset++) {
                if (result[index + offset] != targetBytes[offset]) {
                    matched = false;
                    break;
                }
            }
            if (matched) {
                System.arraycopy(replacementBytes, 0, result, index, replacementBytes.length);
                index += targetBytes.length - 1;
            }
        }
        return result;
    }

    private interface CoordinateTestExtPoint extends GXExtensionPoint {
    }

    private interface NotExtensionPoint {
    }
}

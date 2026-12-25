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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GXBizScenarioTest {
    @Test
    void buildsExpectedIdentities() {
        GXBizScenario scenario = GXBizScenario.valueOf("biz", "useCase", "scenario");

        assertEquals("biz.useCase.scenario", scenario.getUniqueIdentity());
        assertEquals("biz.useCase.#defaultScenario#", scenario.getIdentityWithDefaultScenario());
        assertEquals("biz.#defaultUseCase#.#defaultScenario#", scenario.getIdentityWithDefaultUseCase());
        assertEquals("#defaultBizId#.#defaultUseCase#.#defaultScenario#", GXBizScenario.newDefault().getUniqueIdentity());
    }

    @Test
    void isAStableValueObject() {
        GXBizScenario first = GXBizScenario.valueOf("biz", "useCase", "scenario");
        GXBizScenario second = GXBizScenario.valueOf("biz", "useCase", "scenario");

        assertEquals(first, second);
        assertEquals(first.hashCode(), second.hashCode());
        assertEquals("biz.useCase.scenario", first.toString());
    }

    @Test
    void rejectsBlankParts() {
        assertThrows(IllegalArgumentException.class, () -> GXBizScenario.valueOf(null, "useCase", "scenario"));
        assertThrows(IllegalArgumentException.class, () -> GXBizScenario.valueOf(" ", "useCase", "scenario"));
        assertThrows(IllegalArgumentException.class, () -> GXBizScenario.valueOf("biz", "", "scenario"));
        assertThrows(IllegalArgumentException.class, () -> GXBizScenario.valueOf("biz", "useCase", "  "));
    }

    @Test
    void rejectsPartsContainingIdentitySeparator() {
        assertThrows(IllegalArgumentException.class, () -> GXBizScenario.valueOf("biz.id", "useCase", "scenario"));
        assertThrows(IllegalArgumentException.class, () -> GXBizScenario.valueOf("biz", "use.case", "scenario"));
        assertThrows(IllegalArgumentException.class, () -> GXBizScenario.valueOf("biz", "useCase", "sce.nario"));
    }

    @Test
    void fromUniqueIdentityRestoresEquivalentScenario() {
        GXBizScenario scenario = GXBizScenario.fromUniqueIdentity("biz.useCase.scenario");

        assertEquals(GXBizScenario.valueOf("biz", "useCase", "scenario"), scenario);
        assertEquals(scenario, GXBizScenario.fromUniqueIdentity(scenario.getUniqueIdentity()));
        assertEquals(GXBizScenario.newDefault(), GXBizScenario.fromUniqueIdentity(GXBizScenario.newDefault().getUniqueIdentity()));
    }

    @Test
    void fromUniqueIdentityRejectsWrongSegmentCount() {
        IllegalArgumentException twoSegments = assertThrows(IllegalArgumentException.class,
                () -> GXBizScenario.fromUniqueIdentity("biz.useCase"));
        IllegalArgumentException fourSegments = assertThrows(IllegalArgumentException.class,
                () -> GXBizScenario.fromUniqueIdentity("biz.useCase.scenario.extra"));
        IllegalArgumentException empty = assertThrows(IllegalArgumentException.class,
                () -> GXBizScenario.fromUniqueIdentity(""));

        assertTrue(twoSegments.getMessage().contains("actual=2"));
        assertTrue(fourSegments.getMessage().contains("actual=4"));
        assertTrue(empty.getMessage().contains("actual=1"));
    }

    @Test
    void fromUniqueIdentityRejectsBlankSegment() {
        IllegalArgumentException blankMiddle = assertThrows(IllegalArgumentException.class,
                () -> GXBizScenario.fromUniqueIdentity("biz..scenario"));
        IllegalArgumentException blankFirst = assertThrows(IllegalArgumentException.class,
                () -> GXBizScenario.fromUniqueIdentity(".useCase.scenario"));

        assertTrue(blankMiddle.getMessage().contains("segment[2]"));
        assertTrue(blankMiddle.getMessage().contains("actual=3"));
        assertTrue(blankFirst.getMessage().contains("segment[1]"));
        assertTrue(blankFirst.getMessage().contains("actual=3"));
    }

    @Test
    void fromUniqueIdentityRejectsWhitespaceOnlySegment() {
        IllegalArgumentException blankFirst = assertThrows(IllegalArgumentException.class,
                () -> GXBizScenario.fromUniqueIdentity(" .useCase.scenario"));
        IllegalArgumentException blankMiddle = assertThrows(IllegalArgumentException.class,
                () -> GXBizScenario.fromUniqueIdentity("biz. .scenario"));
        IllegalArgumentException blankLast = assertThrows(IllegalArgumentException.class,
                () -> GXBizScenario.fromUniqueIdentity("biz.useCase. "));

        assertTrue(blankFirst.getMessage().contains("segment[1]"));
        assertTrue(blankFirst.getMessage().contains("actual=3"));
        assertTrue(blankMiddle.getMessage().contains("segment[2]"));
        assertTrue(blankMiddle.getMessage().contains("actual=3"));
        assertTrue(blankLast.getMessage().contains("segment[3]"));
        assertTrue(blankLast.getMessage().contains("actual=3"));
    }

    @Test
    void invalidIdentityDiagnosticsAreAsciiSafe() {
        IllegalArgumentException failure = assertThrows(IllegalArgumentException.class,
                () -> GXBizScenario.fromUniqueIdentity("订单. .场景"));

        assertTrue(failure.getMessage().contains("segment[2]"));
        assertTrue(failure.getMessage().contains("actual=3"));
        assertTrue(failure.getMessage().contains("\\u"));
        assertTrue(failure.getMessage().chars().allMatch(character -> character < 128));
    }

    @Test
    void serializationRoundTripPreservesDerivedIdentities() throws Exception {
        GXBizScenario scenario = GXBizScenario.valueOf("biz", "useCase", "scenario");

        GXBizScenario restored = deserialize(serialize(scenario));

        assertEquals(scenario, restored);
        assertEquals(scenario.hashCode(), restored.hashCode());
        assertEquals(scenario.getUniqueIdentity(), restored.getUniqueIdentity());
        assertEquals(scenario.getIdentityWithDefaultScenario(), restored.getIdentityWithDefaultScenario());
        assertEquals(scenario.getIdentityWithDefaultUseCase(), restored.getIdentityWithDefaultUseCase());
    }

    @Test
    void deserializationRejectsTamperedBizIdSegment() throws Exception {
        byte[] bytes = serialize(GXBizScenario.valueOf("bizIdValue", "useCase", "scenario"));
        byte[] tampered = replaceAscii(bytes, "bizIdValue", "bizId.Valu");

        assertThrows(InvalidObjectException.class, () -> deserialize(tampered));
    }

    @Test
    void deserializationRejectsTamperedDerivedIdentity() throws Exception {
        byte[] bytes = serialize(GXBizScenario.valueOf("biz", "useCase", "scenario"));
        byte[] tampered = replaceAscii(bytes, "#defaultScenario#", "#defaultScenari0#");

        assertThrows(InvalidObjectException.class, () -> deserialize(tampered));
    }

    private byte[] serialize(GXBizScenario scenario) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (ObjectOutputStream stream = new ObjectOutputStream(output)) {
            stream.writeObject(scenario);
        }
        return output.toByteArray();
    }

    private GXBizScenario deserialize(byte[] bytes) throws IOException, ClassNotFoundException {
        try (ObjectInputStream input = new ObjectInputStream(new ByteArrayInputStream(bytes))) {
            return (GXBizScenario) input.readObject();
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
}

package cn.maple.extension;

import lombok.Getter;

import java.io.InvalidObjectException;
import java.io.Serial;
import java.io.Serializable;
import java.util.Locale;
import java.util.Objects;

/**
 * Business scenario identifier: bizId + useCase + scenario.
 */
@Getter
public final class GXBizScenario implements Serializable {
    @Serial
    private static final long serialVersionUID = 1L;
    public static final String DEFAULT_BIZ_ID = "#defaultBizId#";
    public static final String DEFAULT_USE_CASE = "#defaultUseCase#";
    public static final String DEFAULT_SCENARIO = "#defaultScenario#";

    private static final String DOT_SEPARATOR = ".";
    private static final char DOT = '.';

    private final String bizId;
    private final String useCase;
    private final String scenario;
    private final String uniqueIdentity;
    private final String identityWithDefaultScenario;
    private final String identityWithDefaultUseCase;

    private GXBizScenario(String bizId, String useCase, String scenario) {
        this.bizId = requireText(bizId, "bizId");
        this.useCase = requireText(useCase, "useCase");
        this.scenario = requireText(scenario, "scenario");
        this.uniqueIdentity = this.bizId + DOT_SEPARATOR + this.useCase + DOT_SEPARATOR + this.scenario;
        this.identityWithDefaultScenario = this.bizId + DOT_SEPARATOR + this.useCase + DOT_SEPARATOR + DEFAULT_SCENARIO;
        this.identityWithDefaultUseCase = this.bizId + DOT_SEPARATOR + DEFAULT_USE_CASE + DOT_SEPARATOR + DEFAULT_SCENARIO;
    }

    @Serial
    private Object readResolve() throws InvalidObjectException {
        try {
            GXBizScenario restored = GXBizScenario.valueOf(bizId, useCase, scenario);
            if (!restored.uniqueIdentity.equals(uniqueIdentity)
                    || !restored.identityWithDefaultScenario.equals(identityWithDefaultScenario)
                    || !restored.identityWithDefaultUseCase.equals(identityWithDefaultUseCase)) {
                throw new InvalidObjectException("Biz scenario derived identities do not match segments");
            }
            return restored;
        } catch (IllegalArgumentException | NullPointerException invalid) {
            throw new InvalidObjectException("Invalid biz scenario: "
                    + asciiSafe(String.valueOf(invalid.getMessage())));
        }
    }

    public static GXBizScenario valueOf(String bizId, String useCase, String scenario) {
        return new GXBizScenario(bizId, useCase, scenario);
    }

    public static GXBizScenario valueOf(String bizId, String useCase) {
        return GXBizScenario.valueOf(bizId, useCase, DEFAULT_SCENARIO);
    }

    public static GXBizScenario valueOf(String bizId) {
        return GXBizScenario.valueOf(bizId, DEFAULT_USE_CASE, DEFAULT_SCENARIO);
    }

    public static GXBizScenario newDefault() {
        return GXBizScenario.valueOf(DEFAULT_BIZ_ID, DEFAULT_USE_CASE, DEFAULT_SCENARIO);
    }

    /**
     * Restores a scenario from its {@link #getUniqueIdentity()} form.
     *
     * @param uniqueIdentity three dot separated segments: bizId.useCase.scenario
     * @return equivalent scenario instance
     * @throws NullPointerException when {@code uniqueIdentity} is {@code null}
     * @throws IllegalArgumentException when the identity is not exactly three non-blank segments
     */
    public static GXBizScenario fromUniqueIdentity(String uniqueIdentity) {
        Objects.requireNonNull(uniqueIdentity, "uniqueIdentity cannot be null");
        int firstDot = uniqueIdentity.indexOf(DOT);
        int secondDot = firstDot < 0 ? -1 : uniqueIdentity.indexOf(DOT, firstDot + 1);
        validateSegments(uniqueIdentity, firstDot, secondDot);
        return GXBizScenario.valueOf(uniqueIdentity.substring(0, firstDot), uniqueIdentity.substring(firstDot + 1, secondDot),
                uniqueIdentity.substring(secondDot + 1));
    }

    /**
     * Validates an identity without building a scenario instance.
     * <p>
     * Coordinate construction calls this instead of {@link #fromUniqueIdentity(String)}: a coordinate
     * only needs the validation, so building a scenario would allocate three derived identities on a
     * path executed once per lookup. Both entry points share {@code validateSegments}, therefore
     * format failures for non-empty identities have identical messages; a null or whole blank
     * identity is rejected by each entry point's own precondition.
     *
     * @param uniqueIdentity three dot separated segments: bizId.useCase.scenario
     * @throws IllegalArgumentException when the identity is not exactly three non-blank segments
     */
    static void validateUniqueIdentity(String uniqueIdentity) {
        Objects.requireNonNull(uniqueIdentity, "uniqueIdentity cannot be null");
        int firstDot = uniqueIdentity.indexOf(DOT);
        int secondDot = firstDot < 0 ? -1 : uniqueIdentity.indexOf(DOT, firstDot + 1);
        validateSegments(uniqueIdentity, firstDot, secondDot);
    }

    private static void validateSegments(String uniqueIdentity, int firstDot, int secondDot) {
        if (firstDot < 0 || secondDot < 0 || uniqueIdentity.indexOf(DOT, secondDot + 1) >= 0) {
            int segmentCount = 1;
            for (int index = 0; index < uniqueIdentity.length(); index++) {
                if (uniqueIdentity.charAt(index) == DOT) {
                    segmentCount++;
                }
            }
            throw new IllegalArgumentException("Biz scenario unique identity must contain 3 segments separated by '.', actual="
                    + segmentCount + ", value=" + asciiSafe(uniqueIdentity));
        }
        if (isBlankSegment(uniqueIdentity, 0, firstDot)) {
            throw new IllegalArgumentException("Biz scenario unique identity segment[1] cannot be blank, actual=3, value="
                    + asciiSafe(uniqueIdentity));
        }
        if (isBlankSegment(uniqueIdentity, firstDot + 1, secondDot)) {
            throw new IllegalArgumentException("Biz scenario unique identity segment[2] cannot be blank, actual=3, value="
                    + asciiSafe(uniqueIdentity));
        }
        if (isBlankSegment(uniqueIdentity, secondDot + 1, uniqueIdentity.length())) {
            throw new IllegalArgumentException("Biz scenario unique identity segment[3] cannot be blank, actual=3, value="
                    + asciiSafe(uniqueIdentity));
        }
    }

    private static boolean isBlankSegment(String value, int start, int end) {
        for (int index = start; index < end; index++) {
            if (!Character.isWhitespace(value.charAt(index))) {
                return false;
            }
        }
        return true;
    }

    static String asciiSafe(String value) {
        StringBuilder builder = new StringBuilder(value.length());
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            if (character < 0x20 || character > 0x7E) {
                builder.append(String.format(Locale.ROOT, "\\u%04x", (int) character));
            } else {
                builder.append(character);
            }
        }
        return builder.toString();
    }

    private static String requireText(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + " cannot be blank");
        }
        if (value.contains(DOT_SEPARATOR)) {
            throw new IllegalArgumentException(fieldName + " cannot contain '.'");
        }
        return value;
    }

    @Override
    public int hashCode() {
        int result = 1;
        result = 31 * result + bizId.hashCode();
        result = 31 * result + useCase.hashCode();
        result = 31 * result + scenario.hashCode();
        return result;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof GXBizScenario other)) {
            return false;
        }
        return Objects.equals(bizId, other.bizId)
                && Objects.equals(useCase, other.useCase)
                && Objects.equals(scenario, other.scenario);
    }

    @Override
    public String toString() {
        return getUniqueIdentity();
    }
}

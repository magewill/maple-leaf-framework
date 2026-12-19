package cn.maple.core.datasource.aspect.mybatis.support;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.convert.Convert;
import cn.hutool.core.lang.Dict;
import cn.hutool.core.lang.TypeReference;
import cn.hutool.core.text.CharSequenceUtil;
import cn.hutool.core.util.ObjectUtil;
import cn.maple.core.datasource.constant.GXMyBatisEventConstant;
import cn.maple.core.datasource.enums.GXMyBatisListenerDegradeReasonEnums;
import cn.maple.core.framework.dto.inner.GXBaseQueryParamInnerDto;
import cn.maple.core.framework.dto.inner.condition.GXCondition;
import cn.maple.core.framework.dto.inner.condition.GXConditionRaw;
import cn.maple.core.framework.dto.inner.condition.GXExclusionDeletedFieldCondition;
import cn.maple.core.framework.dto.inner.condition.GXIgnoreDataFilterCondition;
import cn.maple.core.framework.dto.inner.field.GXUpdateField;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.temporal.Temporal;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Builders for the payload fragments shared by the delete, soft-delete and update-field aspects.
 *
 * <p>Those writes render conditions and update fields the same way. Keeping the rendering here stops
 * the degrade rules ({@code conditionLossless}, {@code degradeReasons}, {@code rawConditionSql}) from
 * drifting between aspects (FR-009/FR-010). The value probes are shared with the strict-snapshot scan
 * of {@link GXMyBatisListenerEventPublisher}, so "unsnapshotable" means the same in both.</p>
 */
@Slf4j
public final class GXMyBatisListenerPayloadUtils {
    private GXMyBatisListenerPayloadUtils() {
    }

    /**
     * Renders a condition list into the structured condition fields plus the raw SQL fallback.
     *
     * <p>A raw condition that cannot be rendered is recorded as a {@code PARSE_ERROR} degrade reason
     * instead of being dropped silently, because a skipped condition makes the payload lossy
     * (FR-009/FR-010).</p>
     */
    public static Dict conditionPayload(@Nullable List<GXCondition<?>> conditions) {
        Dict conditionFieldData = Dict.create();
        Dict keyOperatorPairs = Dict.create();
        List<String> rawConditions = new ArrayList<>();
        List<GXMyBatisListenerDegradeReasonEnums> degradeReasons = new ArrayList<>();
        for (GXCondition<?> condition : CollUtil.emptyIfNull(conditions)) {
            if (ObjectUtil.isNull(condition)) {
                continue;
            }
            if (condition instanceof GXExclusionDeletedFieldCondition
                    || condition instanceof GXIgnoreDataFilterCondition) {
                // Framework-internal markers steer SQL rendering; they are not user conditions and
                // must not surface as a fabricated field/value pair in the listener payload.
                continue;
            }
            if (condition instanceof GXConditionRaw rawCondition) {
                if (appendRawCondition(rawCondition, rawConditions, degradeReasons)) {
                    // Typed conditions cannot represent this fragment, so the structured form is
                    // incomplete even when the raw SQL could be rendered (FR-009/FR-010).
                    addReason(degradeReasons, GXMyBatisListenerDegradeReasonEnums.RAW_CONDITION);
                }
                continue;
            }
            String fieldExpression = condition.getFieldExpression();
            if (CharSequenceUtil.isBlank(fieldExpression)) {
                // A condition without a field cannot be represented; dropping it silently would make
                // the structured condition look complete when it is not (FR-009/FR-010).
                addReason(degradeReasons, GXMyBatisListenerDegradeReasonEnums.UNSUPPORTED_EXPRESSION);
                continue;
            }
            String field = CharSequenceUtil.toCamelCase(fieldExpression);
            if (conditionFieldData.containsKey(field)) {
                // A second condition on the same field (for example GE + LE range) cannot be
                // represented by one field/value pair; publishing the last value would falsify the
                // condition (FR-009/FR-010).
                addReason(degradeReasons, GXMyBatisListenerDegradeReasonEnums.DUPLICATE_FIELD);
                continue;
            }
            conditionFieldData.set(field, condition.getFieldValue());
            String operator = condition.getOp();
            if (CharSequenceUtil.isNotBlank(operator)) {
                keyOperatorPairs.set(field, normalizeOperator(operator));
            }
        }
        boolean lossless = degradeReasons.isEmpty();
        return Dict.create()
                .set(GXMyBatisEventConstant.CONDITION_FIELD_DATA, lossless ? conditionFieldData : Dict.create())
                .set(GXMyBatisEventConstant.KEY_OPERATOR_PAIRS, lossless ? keyOperatorPairs : Dict.create())
                .set(GXMyBatisEventConstant.CONDITION_LOSSLESS, lossless)
                .set(GXMyBatisEventConstant.DEGRADE_REASONS, List.copyOf(degradeReasons))
                .set(GXMyBatisEventConstant.RAW_CONDITION_SQL, String.join(" AND ", rawConditions));
    }

    /**
     * Renders update fields keyed by their camel-cased column name.
     *
     * <p>An entry without a column name must not inject a {@code null} key into the payload listeners
     * read (contracts/event-payload.md).</p>
     */
    public static Dict updateFieldPayload(@Nullable List<GXUpdateField<?>> updateFields) {
        Dict updateFieldData = Dict.create();
        for (GXUpdateField<?> updateField : CollUtil.emptyIfNull(updateFields)) {
            if (ObjectUtil.isNull(updateField)) {
                continue;
            }
            String fieldName = updateField.getFieldName();
            if (CharSequenceUtil.isNotEmpty(fieldName)) {
                updateFieldData.set(CharSequenceUtil.toCamelCase(fieldName), updateField.getFieldValue());
            }
        }
        return updateFieldData;
    }

    /**
     * Builds the payload shared by the update-field and soft-delete aspects, which carry the same two
     * arguments ({@code GXBaseQueryParamInnerDto} and the update-field list).
     *
     * <p>Keeping the argument handling here stops the two aspects from drifting apart in what they
     * publish for the same write shape (FR-009/FR-010).</p>
     */
    public static Dict updateFieldConditionPayload(@Nullable Object queryParamArg, @Nullable Object updateFieldArg) {
        if (ObjectUtil.isNull(queryParamArg) || ObjectUtil.isNull(updateFieldArg)) {
            return Dict.create();
        }
        GXBaseQueryParamInnerDto queryParam = Convert.convert(new TypeReference<>() {
        }, queryParamArg);
        List<GXUpdateField<?>> updateFields = Convert.convert(new TypeReference<>() {
        }, updateFieldArg);
        if (ObjectUtil.isNull(queryParam) || ObjectUtil.isNull(queryParam.getCondition()) || ObjectUtil.isNull(updateFields)) {
            return Dict.create();
        }
        Dict payload = Dict.create()
                .set(GXMyBatisEventConstant.UPDATE_FIELD_DATA, updateFieldPayload(updateFields));
        payload.putAll(conditionPayload(queryParam.getCondition()));
        return payload;
    }

    /**
     * Whether a payload value cannot be defensively copied by the event snapshot, so keeping it
     * retains a reference to caller-owned mutable state. Only the exact immutable leaf types and the
     * container/date types copied by {@code GXBaseEvent} are considered snapshotable; custom POJOs,
     * mutable {@link CharSequence}/{@link Number} implementations and other leaves are not.
     */
    public static boolean isUnsnapshotable(@Nullable Object value) {
        if (value == null) {
            return false;
        }
        if (isImmutableLeaf(value) || value instanceof Date || value instanceof Calendar
                || value instanceof Map<?, ?> || value instanceof Collection<?> || value.getClass().isArray()) {
            return false;
        }
        return true;
    }

    private static boolean isImmutableLeaf(Object value) {
        return value instanceof String || value instanceof Boolean || value instanceof Character
                || value instanceof Byte || value instanceof Short || value instanceof Integer
                || value instanceof Long || value instanceof Float || value instanceof Double
                || value instanceof BigInteger || value instanceof BigDecimal || value instanceof Enum<?>
                || value instanceof UUID || value instanceof Temporal;
    }

    private static boolean appendRawCondition(GXConditionRaw rawCondition, List<String> rawConditions,
                                              List<GXMyBatisListenerDegradeReasonEnums> degradeReasons) {
        try {
            String rendered = rawCondition.whereString();
            if (CharSequenceUtil.isBlank(rendered)) {
                // A present raw condition must not disappear from the payload without a degrade marker.
                addReason(degradeReasons, GXMyBatisListenerDegradeReasonEnums.RAW_CONDITION);
                return false;
            }
            rawConditions.add(rendered);
            return true;
        } catch (RuntimeException exception) {
            log.warn("Raw condition skipped from listener payload: {}", exception.getMessage());
            addReason(degradeReasons, GXMyBatisListenerDegradeReasonEnums.PARSE_ERROR);
            return false;
        }
    }

    private static void addReason(List<GXMyBatisListenerDegradeReasonEnums> degradeReasons,
                                  GXMyBatisListenerDegradeReasonEnums reason) {
        if (!degradeReasons.contains(reason)) {
            degradeReasons.add(reason);
        }
    }

    /**
     * Normalizes the structured-condition operators to the same vocabulary the update-event parser
     * uses, so listeners do not have to treat {@code is} / {@code !=} as different names.
     */
    private static String normalizeOperator(String operator) {
        if ("is".equalsIgnoreCase(operator)) {
            return "is null";
        }
        if ("is not".equalsIgnoreCase(operator)) {
            return "is not null";
        }
        if ("!=".equals(operator)) {
            return "<>";
        }
        return operator;
    }
}

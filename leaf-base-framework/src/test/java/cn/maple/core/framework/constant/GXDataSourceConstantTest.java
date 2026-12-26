package cn.maple.core.framework.constant;

import cn.hutool.core.lang.Dict;
import cn.maple.core.framework.dto.inner.condition.*;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class GXDataSourceConstantTest {
    private static GXCondition<?> createCondition(String op, Object value) {
        Dict data = Dict.create()
                .set("tableNameAlias", "t")
                .set("fieldName", "amount")
                .set("value", value);
        Function<Dict, GXCondition<?>> function = GXDataSourceConstant.getFunction(op);
        assertNotNull(function, "Missing condition function for op: " + op);
        GXCondition<?> condition = function.apply(data);
        assertNotNull(condition);
        return condition;
    }

    @Test
    void shouldExposeUnmodifiableConditionFunctionMap() {
        assertThrows(UnsupportedOperationException.class,
                () -> GXDataSourceConstant.CONDITION_FUNCTION.put("custom", data -> null));
        assertThrows(UnsupportedOperationException.class, GXDataSourceConstant.CONDITION_FUNCTION::clear);
        assertEquals(17, GXDataSourceConstant.CONDITION_FUNCTION.size());
    }

    @Test
    void shouldReturnNullWhenOperatorIsUnknown() {
        assertNull(GXDataSourceConstant.getFunction("unknown"));
    }

    @Test
    void shouldMapAllSupportedOperatorsToExpectedConditions() {
        Map<String, Class<? extends GXCondition<?>>> scalarNumberOps = Map.of(
                GXBuilderConstant.EQ, GXConditionEQ.class,
                GXBuilderConstant.NOT_EQ, GXConditionNE.class,
                GXBuilderConstant.LT, GXConditionLT.class,
                GXBuilderConstant.LE, GXConditionLE.class,
                GXBuilderConstant.GT, GXConditionGT.class,
                GXBuilderConstant.GE, GXConditionGE.class);
        scalarNumberOps.forEach((op, expectedType) ->
                assertInstanceOf(expectedType, createCondition(op, 18)));

        assertInstanceOf(GXConditionIn.class, createCondition(GXBuilderConstant.IN, Set.of(1, 2)));
        assertInstanceOf(GXConditionStrIn.class, createCondition(GXBuilderConstant.STR_IN, Set.of("a", "b")));
        assertInstanceOf(GXConditionNotIn.class, createCondition(GXBuilderConstant.NOT_IN, Set.of(1, 2)));
        assertInstanceOf(GXConditionStrNotIn.class, createCondition(GXBuilderConstant.STR_NOT_IN, Set.of("a", "b")));
        assertInstanceOf(GXConditionLikeFull.class, createCondition(GXBuilderConstant.LIKE, "alpha"));
        assertInstanceOf(GXConditionLikeLeft.class, createCondition(GXBuilderConstant.LEFT_LIKE, "alpha"));
        assertInstanceOf(GXConditionLikeRight.class, createCondition(GXBuilderConstant.RIGHT_LIKE, "alpha"));
        assertInstanceOf(GXConditionIsNULL.class, createCondition(GXBuilderConstant.IS_NULL, null));
        assertInstanceOf(GXConditionStrEQ.class, createCondition(GXBuilderConstant.STR_EQ, "alpha"));
        assertInstanceOf(GXConditionStrNE.class, createCondition(GXBuilderConstant.STR_NOT_EQ, "alpha"));
        assertInstanceOf(GXExclusionDeletedFieldCondition.class,
                createCondition(GXBuilderConstant.EXCLUSION_DELETED_CONDITION_FLAG, 0));
    }

    @Test
    void shouldPreserveDecimalPrecisionWhenConvertingNumericValues() {
        GXCondition<?> doubleCondition = createCondition(GXBuilderConstant.LE, 10.5d);
        assertEquals(10.5d, doubleCondition.getValue());
        assertEquals(10.5d, doubleCondition.getParamMap().values().iterator().next());

        GXCondition<?> decimalStringCondition = createCondition(GXBuilderConstant.GE, "10.5");
        assertEquals(new BigDecimal("10.5"), decimalStringCondition.getValue());

        GXCondition<?> integralStringCondition = createCondition(GXBuilderConstant.EQ, "18");
        assertEquals(18L, integralStringCondition.getValue());

        GXCondition<?> integralNumberCondition = createCondition(GXBuilderConstant.NOT_EQ, 18);
        assertEquals(18L, integralNumberCondition.getValue());
        assertInstanceOf(Long.class, integralNumberCondition.getValue());

        GXCondition<?> wholeDoubleCondition = createCondition(GXBuilderConstant.EQ, 10.0d);
        assertEquals(10L, wholeDoubleCondition.getValue());
        assertInstanceOf(Long.class, wholeDoubleCondition.getValue());

        GXCondition<?> bigDecimalCondition = createCondition(GXBuilderConstant.LT, new BigDecimal("18.00"));
        assertEquals(18L, bigDecimalCondition.getValue());
    }
}

package cn.maple.core.framework.constant;

import cn.hutool.core.convert.Convert;
import cn.hutool.core.lang.Dict;
import cn.maple.core.framework.dto.inner.condition.*;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * 表查询条件操作符到 {@link GXCondition} 工厂的映射常量。
 *
 * <p>{@link #CONDITION_FUNCTION} 在类加载时一次性构建并暴露为只读视图，不支持运行时注册自定义操作符；
 * 操作符键取自 {@link GXBuilderConstant}，按常量值精确匹配（区分大小写）。数值比较操作符保留小数精度，
 * 可无损表示为 {@link Long} 的整数值统一归一化为 {@link Long}。</p>
 */
public class GXDataSourceConstant {
    /**
     * 操作符到条件构建函数的只读映射。映射入参为 {@link Dict}，需包含
     * {@code tableNameAlias}、{@code fieldName}、{@code value} 三个键。
     */
    public static final Map<String, Function<Dict, GXCondition<?>>> CONDITION_FUNCTION = buildConditionFunctions();

    /**
     * 忽略数据过滤条件的操作符标记值，{@link GXCondition#whereString()} 遇到该值时返回空串。
     */
    public static final String IGNORE_DATA_FILTER_CONDITION_OP_VALUE = "IGNORE_DATA_FILTER_CONDITION_OP_VALUE";

    @SuppressWarnings("unchecked")
    private static Map<String, Function<Dict, GXCondition<?>>> buildConditionFunctions() {
        Map<String, Function<Dict, GXCondition<?>>> functions = new HashMap<>(32);
        functions.put(GXBuilderConstant.EQ, data -> new GXConditionEQ(data.getStr("tableNameAlias"), data.getStr("fieldName"), toNumber(data.get("value"))));
        functions.put(GXBuilderConstant.STR_EQ, data -> new GXConditionStrEQ(data.getStr("tableNameAlias"), data.getStr("fieldName"), data.getStr("value")));
        functions.put(GXBuilderConstant.STR_NOT_EQ, data -> new GXConditionStrNE(data.getStr("tableNameAlias"), data.getStr("fieldName"), data.getStr("value")));
        functions.put(GXBuilderConstant.IN, data -> new GXConditionIn(data.getStr("tableNameAlias"), data.getStr("fieldName"), (Set<Number>) data.get("value")));
        functions.put(GXBuilderConstant.STR_IN, data -> new GXConditionStrIn(data.getStr("tableNameAlias"), data.getStr("fieldName"), (Set<String>) data.get("value")));
        functions.put(GXBuilderConstant.NOT_IN, data -> new GXConditionNotIn(data.getStr("tableNameAlias"), data.getStr("fieldName"), (Set<Number>) data.get("value")));
        functions.put(GXBuilderConstant.STR_NOT_IN, data -> new GXConditionStrNotIn(data.getStr("tableNameAlias"), data.getStr("fieldName"), (Set<String>) data.get("value")));
        functions.put(GXBuilderConstant.RIGHT_LIKE, data -> new GXConditionLikeRight(data.getStr("tableNameAlias"), data.getStr("fieldName"), data.getStr("value")));
        functions.put(GXBuilderConstant.LIKE, data -> new GXConditionLikeFull(data.getStr("tableNameAlias"), data.getStr("fieldName"), data.getStr("value")));
        functions.put(GXBuilderConstant.LEFT_LIKE, data -> new GXConditionLikeLeft(data.getStr("tableNameAlias"), data.getStr("fieldName"), data.getStr("value")));
        functions.put(GXBuilderConstant.GE, data -> new GXConditionGE(data.getStr("tableNameAlias"), data.getStr("fieldName"), toNumber(data.get("value"))));
        functions.put(GXBuilderConstant.GT, data -> new GXConditionGT(data.getStr("tableNameAlias"), data.getStr("fieldName"), toNumber(data.get("value"))));
        functions.put(GXBuilderConstant.LE, data -> new GXConditionLE(data.getStr("tableNameAlias"), data.getStr("fieldName"), toNumber(data.get("value"))));
        functions.put(GXBuilderConstant.LT, data -> new GXConditionLT(data.getStr("tableNameAlias"), data.getStr("fieldName"), toNumber(data.get("value"))));
        functions.put(GXBuilderConstant.NOT_EQ, data -> new GXConditionNE(data.getStr("tableNameAlias"), data.getStr("fieldName"), toNumber(data.get("value"))));
        functions.put(GXBuilderConstant.IS_NULL, data -> new GXConditionIsNULL(data.getStr("tableNameAlias"), data.getStr("fieldName")));
        functions.put(GXBuilderConstant.EXCLUSION_DELETED_CONDITION_FLAG, data -> new GXExclusionDeletedFieldCondition(data.getStr("tableNameAlias"), data.getStr("fieldName"), data.getLong("value")));
        return Collections.unmodifiableMap(functions);
    }

    private static @Nullable Number toNumber(@Nullable Object value) {
        @Nullable Number number = Convert.toNumber(value);
        if (number == null) {
            return null;
        }
        if (number instanceof Byte || number instanceof Short || number instanceof Integer || number instanceof Long) {
            return number.longValue();
        }
        if (number instanceof BigInteger integer) {
            try {
                return integer.longValueExact();
            } catch (ArithmeticException ignored) {
                return integer;
            }
        }
        if (number instanceof BigDecimal decimal) {
            try {
                return decimal.longValueExact();
            } catch (ArithmeticException ignored) {
                return decimal;
            }
        }
        if (number instanceof Double || number instanceof Float) {
            double doubleValue = number.doubleValue();
            if (Double.isFinite(doubleValue)) {
                try {
                    return BigDecimal.valueOf(doubleValue).longValueExact();
                } catch (ArithmeticException ignored) {
                    return number;
                }
            }
            return number;
        }
        return number;
    }

    private GXDataSourceConstant() {
    }

    /**
     * 获取操作符对应的条件构建函数。
     *
     * @param op 条件操作符，取值见 {@link GXBuilderConstant}
     * @return 条件构建函数；操作符未注册时返回 {@code null}
     */
    public static @Nullable Function<Dict, GXCondition<?>> getFunction(String op) {
        return CONDITION_FUNCTION.get(op);
    }
}

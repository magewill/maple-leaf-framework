package cn.maple.core.datasource.aspect.mybatis;

import cn.hutool.core.convert.Convert;
import cn.hutool.core.lang.Dict;
import cn.hutool.core.text.CharSequenceUtil;
import cn.hutool.core.util.ObjectUtil;
import cn.maple.core.datasource.aspect.mybatis.support.GXMyBatisListenerAspectSupport;
import cn.maple.core.datasource.aspect.mybatis.support.GXMyBatisListenerEventPublisher;
import cn.maple.core.datasource.constant.GXMyBatisEventConstant;
import cn.maple.core.datasource.enums.GXModelEventNamingEnums;
import cn.maple.core.datasource.enums.GXMyBatisListenerDegradeReasonEnums;
import com.baomidou.mybatisplus.core.conditions.AbstractWrapper;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.toolkit.Constants;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import lombok.extern.slf4j.Slf4j;
import net.sf.jsqlparser.expression.BinaryExpression;
import net.sf.jsqlparser.expression.BooleanValue;
import net.sf.jsqlparser.expression.DateValue;
import net.sf.jsqlparser.expression.DoubleValue;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.ExpressionVisitorAdapter;
import net.sf.jsqlparser.expression.JdbcParameter;
import net.sf.jsqlparser.expression.LongValue;
import net.sf.jsqlparser.expression.NotExpression;
import net.sf.jsqlparser.expression.SignedExpression;
import net.sf.jsqlparser.expression.StringValue;
import net.sf.jsqlparser.expression.TimeValue;
import net.sf.jsqlparser.expression.TimestampValue;
import net.sf.jsqlparser.expression.operators.conditional.AndExpression;
import net.sf.jsqlparser.expression.operators.conditional.OrExpression;
import net.sf.jsqlparser.expression.operators.conditional.XorExpression;
import net.sf.jsqlparser.expression.operators.relational.Between;
import net.sf.jsqlparser.expression.operators.relational.ExistsExpression;
import net.sf.jsqlparser.expression.operators.relational.ExpressionList;
import net.sf.jsqlparser.expression.operators.relational.InExpression;
import net.sf.jsqlparser.expression.operators.relational.IsBooleanExpression;
import net.sf.jsqlparser.expression.operators.relational.IsNullExpression;
import net.sf.jsqlparser.expression.operators.relational.LikeExpression;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.schema.Column;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collection;
import java.util.Date;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Aspect
@Component
@Slf4j
public class GXMyBatisPlusUpdateEntityAspect {
    private static final Cache<String, ConditionParseResult> WHERE_SQL_CONDITION_CACHE = Caffeine.newBuilder()
            .maximumSize(2048)
            .expireAfterAccess(1, TimeUnit.DAYS)
            .build();
    private static final Pattern WHERE_PARAM_NAME_PATTERN = Pattern.compile(
            "#\\{[^}]*?\\.(" + Constants.WRAPPER_PARAM + "\\d+)(?:[,}])"
    );
    private static final int MAX_SNAPSHOT_COPY_DEPTH = 32;

    private final GXMyBatisListenerEventPublisher eventPublisher;

    public GXMyBatisPlusUpdateEntityAspect(GXMyBatisListenerEventPublisher eventPublisher) {
        this.eventPublisher = eventPublisher;
    }

    @Around("""
            target(cn.maple.core.datasource.mapper.GXBaseMapper)
            && (
                execution(int com.baomidou.mybatisplus.core.mapper.BaseMapper.update(
                    Object, com.baomidou.mybatisplus.core.conditions.Wrapper
                ))
                || execution(int com.baomidou.mybatisplus.core.mapper.BaseMapper.update(
                    com.baomidou.mybatisplus.core.conditions.Wrapper
                ))
                || execution(int com.baomidou.mybatisplus.core.mapper.BaseMapper.updateById(Object))
            )
            """)
    public Object around(ProceedingJoinPoint point) throws Throwable {
        Object proceed = point.proceed();
        if (!GXMyBatisListenerAspectSupport.isSuccessfulResult(proceed)) {
            return proceed;
        }
        GXMyBatisListenerAspectSupport.publishIfDeclared(eventPublisher, point,
                GXModelEventNamingEnums.SYNC_UPDATE_ENTITY, GXModelEventNamingEnums.ASYNC_UPDATE_ENTITY,
                () -> handlePointArgs(point));
        return proceed;
    }

    private Dict handlePointArgs(ProceedingJoinPoint point) {
        Object[] args = point.getArgs();
        if (ObjectUtil.isEmpty(args)) {
            return Dict.create();
        }

        Object entity = args[0];
        String operation = ((MethodSignature) point.getSignature()).getName();
        if (CharSequenceUtil.equals(operation, "updateById")) {
            if (ObjectUtil.isNull(entity)) {
                return Dict.create();
            }
            return Dict.create()
                    .set(GXMyBatisEventConstant.OPERATION, operation)
                    .set(GXMyBatisEventConstant.ENTITY_DATA, Convert.convert(Dict.class, entity))
                    .set(GXMyBatisEventConstant.KEY_OPERATOR_PAIRS, Dict.create())
                    .set(GXMyBatisEventConstant.KEY_VALUE_PAIRS, Dict.create())
                    .set(GXMyBatisEventConstant.CONDITION_LOSSLESS, Boolean.TRUE)
                    .set(GXMyBatisEventConstant.DEGRADE_REASONS, List.of())
                    // The primary-key condition is carried by entityData, so the raw condition is
                    // intentionally empty rather than absent (contracts/event-payload.md 空值语义).
                    .set(GXMyBatisEventConstant.RAW_WHERE_SQL, "")
                    .set(GXMyBatisEventConstant.RAW_CONDITION_SQL, "")
                    .set(GXMyBatisEventConstant.SNAPSHOT_DEGRADED, Boolean.FALSE);
        }
        if (args.length < 2) {
            // Wrapper-only update (BaseMapper.update(Wrapper)): there is no entity argument, so the
            // condition is the first argument and entityData stays empty (FR-012 coverage).
            return buildUpdatePayload(operation, Dict.create(), handleUpdateWrapper(args[0]));
        }
        Dict updateCondition = handleUpdateWrapper(args[1]);
        Dict entityData = ObjectUtil.isNull(entity) ? Dict.create() : Convert.convert(Dict.class, entity);
        return buildUpdatePayload(operation, entityData, updateCondition);
    }

    private Dict buildUpdatePayload(String operation, Dict entityData, Dict updateCondition) {
        return Dict.create()
                .set(GXMyBatisEventConstant.OPERATION, operation)
                .set(GXMyBatisEventConstant.ENTITY_DATA, entityData)
                .set(GXMyBatisEventConstant.KEY_OPERATOR_PAIRS,
                        updateCondition.get(GXMyBatisEventConstant.KEY_OPERATOR_PAIRS))
                .set(GXMyBatisEventConstant.KEY_VALUE_PAIRS,
                        updateCondition.get(GXMyBatisEventConstant.KEY_VALUE_PAIRS))
                .set(GXMyBatisEventConstant.RAW_WHERE_SQL, updateCondition.getStr(GXMyBatisEventConstant.RAW_WHERE_SQL))
                .set(GXMyBatisEventConstant.RAW_CONDITION_SQL,
                        updateCondition.getStr(GXMyBatisEventConstant.RAW_CONDITION_SQL))
                .set(GXMyBatisEventConstant.CONDITION_LOSSLESS,
                        Convert.toBool(updateCondition.get(GXMyBatisEventConstant.CONDITION_LOSSLESS), Boolean.FALSE))
                .set(GXMyBatisEventConstant.DEGRADE_REASONS,
                        updateCondition.get(GXMyBatisEventConstant.DEGRADE_REASONS))
                .set(GXMyBatisEventConstant.SNAPSHOT_DEGRADED,
                        Convert.toBool(updateCondition.get(GXMyBatisEventConstant.SNAPSHOT_DEGRADED), Boolean.FALSE));
    }

    private Dict handleUpdateWrapper(Object objectWrapper) {
        if (objectWrapper instanceof AbstractWrapper<?, ?, ?> updateWrapper) {
            return parseWhereSQL(updateWrapper);
        }
        String rawSql = objectWrapper instanceof Wrapper<?> wrapper ? wrapper.getTargetSql() : "";
        return degradedConditionPayload(rawSql, List.of(GXMyBatisListenerDegradeReasonEnums.NON_ABSTRACT_WRAPPER));
    }

    /**
     * Parses the wrapper condition into structured fields, falling back to the raw SQL whenever the
     * structured form would not be faithful. {@code conditionLossless} stays {@code false} for every
     * fallback, so a lost condition is always visible to listeners and to the degrade counter
     * (FR-009/FR-010).
     */
    private Dict parseWhereSQL(AbstractWrapper<?, ?, ?> updateWrapper) {
        String whereSQL = updateWrapper.getTargetSql();
        if (CharSequenceUtil.isBlank(whereSQL)) {
            // A wrapper without any condition (for example an UpdateWrapper that only carries
            // set(...) clauses) has nothing to restore, so the empty condition set is lossless.
            // Claiming a degrade here would contradict data-model §3 (a degraded payload must carry
            // the original condition text) and would inflate `degraded` for a faithful payload.
            return losslessConditionPayload(Dict.create(), Dict.create(), "", List.of());
        }

        ConditionParseResult conditionParseResult = WHERE_SQL_CONDITION_CACHE.get(whereSQL, this::extractConditionTokens);
        List<GXMyBatisListenerDegradeReasonEnums> degradeReasons = new ArrayList<>(conditionParseResult.degradeReasons());
        boolean tokensUsable = conditionParseResult.lossless() && !ObjectUtil.isEmpty(conditionParseResult.conditionTokens());
        if (!tokensUsable) {
            if (conditionParseResult.lossless()) {
                // A non-blank condition that produced no token (for example a standalone predicate
                // the visitor cannot represent) must not be reported as a lossless empty condition.
                degradeReasons.add(GXMyBatisListenerDegradeReasonEnums.UNSUPPORTED_EXPRESSION);
            }
            return degradedConditionPayload(whereSQL, degradeReasons);
        }

        Map<String, Object> paramNameValuePairs = updateWrapper.getParamNameValuePairs();
        List<String> whereParamNames = extractWhereParamNames(updateWrapper.getSqlSegment());
        if (ObjectUtil.isNull(paramNameValuePairs)
                || !hasMatchingWhereParameters(conditionParseResult.conditionTokens(), whereParamNames, paramNameValuePairs)) {
            degradeReasons.add(GXMyBatisListenerDegradeReasonEnums.PARAM_MISMATCH);
            return degradedConditionPayload(whereSQL, degradeReasons);
        }

        Dict keyOperatorPairs = Dict.create();
        Dict keyValuePairs = Dict.create();
        int paramNameIndex = 0;
        for (ConditionToken token : conditionParseResult.conditionTokens()) {
            keyOperatorPairs.set(token.field(), token.operator());
            if (token.operands().isEmpty()) {
                keyValuePairs.set(token.field(), null);
                continue;
            }
            List<Object> values = new ArrayList<>(token.operands().size());
            for (Operand operand : token.operands()) {
                if (operand.parameter()) {
                    values.add(snapshotValue(paramNameValuePairs.get(whereParamNames.get(paramNameIndex++))));
                } else {
                    values.add(snapshotValue(operand.literalValue()));
                }
            }
            keyValuePairs.set(token.field(), token.listValue() || values.size() > 1 ? values : values.get(0));
        }
        return losslessConditionPayload(keyOperatorPairs, keyValuePairs, whereSQL, degradeReasons);
    }

    /**
     * A degraded payload keeps the raw SQL because the structured form could not represent it, so
     * {@code conditionLossless} is {@code false} and the reasons stay visible (FR-009/FR-010).
     */
    private Dict degradedConditionPayload(String rawSql, List<GXMyBatisListenerDegradeReasonEnums> degradeReasons) {
        return conditionPayload(Dict.create(), Dict.create(), rawSql, false, degradeReasons);
    }

    /**
     * A lossless payload represents the whole condition structurally.
     */
    private Dict losslessConditionPayload(Dict keyOperatorPairs, Dict keyValuePairs, String rawSql,
                                          List<GXMyBatisListenerDegradeReasonEnums> degradeReasons) {
        return conditionPayload(keyOperatorPairs, keyValuePairs, rawSql, true, degradeReasons);
    }

    /**
     * Both payload variants differ only in whether the structured form is faithful, so they are built
     * here once. Aspect-level condition construction never marks snapshot degradation; the publisher's
     * strict-snapshot scan owns that marker and honours the {@code strict-snapshot} switch.
     */
    private Dict conditionPayload(Dict keyOperatorPairs, Dict keyValuePairs, String rawSql, boolean lossless,
                                  List<GXMyBatisListenerDegradeReasonEnums> degradeReasons) {
        return Dict.create()
                .set(GXMyBatisEventConstant.KEY_OPERATOR_PAIRS, keyOperatorPairs)
                .set(GXMyBatisEventConstant.KEY_VALUE_PAIRS, keyValuePairs)
                .set(GXMyBatisEventConstant.RAW_WHERE_SQL, rawSql)
                .set(GXMyBatisEventConstant.RAW_CONDITION_SQL, rawSql)
                .set(GXMyBatisEventConstant.CONDITION_LOSSLESS, lossless)
                .set(GXMyBatisEventConstant.DEGRADE_REASONS, List.copyOf(degradeReasons))
                .set(GXMyBatisEventConstant.SNAPSHOT_DEGRADED, Boolean.FALSE);
    }

    /**
     * Copies a condition value so listeners cannot reach caller-owned mutable state, using the same
     * supported types as {@code GXBaseEvent} (maps, collections, arrays, dates and calendars) and no
     * serialization or reflective cloning.
     */
    private static @Nullable Object snapshotValue(@Nullable Object rawValue) {
        return snapshotValue(rawValue, new IdentityHashMap<>(), 0);
    }

    private static @Nullable Object snapshotValue(@Nullable Object value, IdentityHashMap<Object, Object> copies, int depth) {
        if (value == null) {
            return null;
        }
        Object existing = copies.get(value);
        if (existing != null) {
            return existing;
        }
        if (value instanceof Date date) {
            Date copy = (Date) date.clone();
            copies.put(value, copy);
            return copy;
        }
        if (value instanceof Calendar calendar) {
            Calendar copy = (Calendar) calendar.clone();
            copies.put(value, copy);
            return copy;
        }
        if (depth > MAX_SNAPSHOT_COPY_DEPTH) {
            return value;
        }
        if (value instanceof Dict dict) {
            Dict copy = Dict.create();
            copies.put(value, copy);
            dict.forEach((key, nested) -> copy.set(key, snapshotValue(nested, copies, depth + 1)));
            return copy;
        }
        if (value instanceof Map<?, ?> map) {
            Map<Object, Object> copy = new LinkedHashMap<>(Math.max(16, map.size() * 2));
            copies.put(value, copy);
            map.forEach((key, nested) -> copy.put(snapshotValue(key, copies, depth + 1),
                    snapshotValue(nested, copies, depth + 1)));
            return copy;
        }
        if (value instanceof Set<?> set) {
            Set<Object> copy = new LinkedHashSet<>();
            copies.put(value, copy);
            set.forEach(nested -> copy.add(snapshotValue(nested, copies, depth + 1)));
            return copy;
        }
        if (value instanceof Collection<?> collection) {
            List<Object> copy = new ArrayList<>(collection.size());
            copies.put(value, copy);
            collection.forEach(nested -> copy.add(snapshotValue(nested, copies, depth + 1)));
            return copy;
        }
        if (value.getClass().isArray()) {
            int length = Array.getLength(value);
            Object copy = Array.newInstance(value.getClass().getComponentType(), length);
            copies.put(value, copy);
            for (int index = 0; index < length; index++) {
                Array.set(copy, index, snapshotValue(Array.get(value, index), copies, depth + 1));
            }
            return copy;
        }
        return value;
    }

    private List<String> extractWhereParamNames(String whereSqlSegment) {
        List<String> paramNames = new ArrayList<>();
        if (CharSequenceUtil.isBlank(whereSqlSegment)) {
            return paramNames;
        }
        Matcher matcher = WHERE_PARAM_NAME_PATTERN.matcher(whereSqlSegment);
        while (matcher.find()) {
            paramNames.add(matcher.group(1));
        }
        return paramNames;
    }

    private boolean hasMatchingWhereParameters(List<ConditionToken> conditionTokens, List<String> whereParamNames,
                                               Map<String, Object> paramNameValuePairs) {
        int expectedParamCount = conditionTokens.stream().mapToInt(ConditionToken::paramCount).sum();
        return expectedParamCount == whereParamNames.size()
                && whereParamNames.stream().allMatch(paramNameValuePairs::containsKey);
    }

    private ConditionParseResult extractConditionTokens(String whereSQL) {
        if (CharSequenceUtil.isBlank(whereSQL)) {
            return new ConditionParseResult(List.of(), false, List.of());
        }
        ConditionTokenVisitor visitor = new ConditionTokenVisitor();
        try {
            Expression expression = CCJSqlParserUtil.parseCondExpression(whereSQL, false);
            if (expression == null) {
                visitor.markLossy(GXMyBatisListenerDegradeReasonEnums.PARSE_ERROR);
            } else {
                expression.accept(visitor, null);
            }
        } catch (Exception exception) {
            log.warn("Failed to parse update wrapper conditions, fallback to raw sql only: {}", whereSQL, exception);
            visitor.markLossy(GXMyBatisListenerDegradeReasonEnums.PARSE_ERROR);
        }
        return visitor.toResult();
    }

    private record Operand(boolean parameter, @Nullable Object literalValue) {
        private static Operand parameterOperand() {
            return new Operand(true, null);
        }

        private static Operand literalOperand(Object value) {
            return new Operand(false, value);
        }
    }

    private record ConditionToken(String field, String operator, List<Operand> operands, boolean listValue) {
        int paramCount() {
            return (int) operands.stream().filter(Operand::parameter).count();
        }
    }

    private record ConditionParseResult(List<ConditionToken> conditionTokens, boolean lossless,
                                        List<GXMyBatisListenerDegradeReasonEnums> degradeReasons) {
    }

    /**
     * Collects one {@link ConditionToken} per {@code AND}-combined condition and records why the
     * structured form cannot represent the condition faithfully: {@code OR} nesting, a computed
     * left-hand side, a complex right-hand side or a repeated field all make the payload lossy
     * (FR-009/FR-010). Only direct column operands and direct parameter/literal values are accepted.
     */
    private static final class ConditionTokenVisitor extends ExpressionVisitorAdapter<Void> {
        private final List<ConditionToken> conditionTokens = new ArrayList<>(8);
        private final List<GXMyBatisListenerDegradeReasonEnums> degradeReasons = new ArrayList<>(2);
        private boolean lossless = true;

        @Override
        public <S> Void visit(AndExpression andExpression, S context) {
            andExpression.getLeftExpression().accept(this, context);
            andExpression.getRightExpression().accept(this, context);
            return null;
        }

        @Override
        public <S> Void visit(OrExpression orExpression, S context) {
            markLossy(GXMyBatisListenerDegradeReasonEnums.OR_EXPRESSION);
            orExpression.getLeftExpression().accept(this, context);
            orExpression.getRightExpression().accept(this, context);
            return null;
        }

        @Override
        public <S> Void visit(Between between, S context) {
            Operand start = parseOperand(between.getBetweenExpressionStart());
            Operand end = parseOperand(between.getBetweenExpressionEnd());
            if (start == null || end == null) {
                markLossy(GXMyBatisListenerDegradeReasonEnums.UNSUPPORTED_EXPRESSION);
                return null;
            }
            appendToken(between.getLeftExpression(), between.isNot() ? "not between" : "between",
                    List.of(start, end), true);
            return null;
        }

        @Override
        public <S> Void visit(InExpression inExpression, S context) {
            if (!(inExpression.getRightExpression() instanceof ExpressionList<?> expressionList)
                    || expressionList.isEmpty()) {
                markLossy(GXMyBatisListenerDegradeReasonEnums.UNSUPPORTED_EXPRESSION);
                return null;
            }
            List<Operand> operands = new ArrayList<>(expressionList.size());
            for (Expression item : expressionList) {
                Operand operand = parseOperand(item);
                if (operand == null) {
                    markLossy(GXMyBatisListenerDegradeReasonEnums.UNSUPPORTED_EXPRESSION);
                    return null;
                }
                operands.add(operand);
            }
            appendToken(inExpression.getLeftExpression(), inExpression.isNot() ? "not in" : "in",
                    List.copyOf(operands), true);
            return null;
        }

        @Override
        public <S> Void visit(IsNullExpression isNullExpression, S context) {
            appendToken(isNullExpression.getLeftExpression(), isNullExpression.isNot() ? "is not null" : "is null",
                    List.of(), false);
            return null;
        }

        @Override
        public <S> Void visit(NotExpression notExpression, S context) {
            // ExpressionVisitorAdapter only visits the inner expression, which would report
            // NOT (age = 1) as the positive age = 1. A negation cannot be represented as one
            // field/operator/value triple, so the payload must degrade (FR-009/FR-010).
            markLossy(GXMyBatisListenerDegradeReasonEnums.NOT_EXPRESSION);
            return null;
        }

        @Override
        public <S> Void visit(ExistsExpression existsExpression, S context) {
            markLossy(GXMyBatisListenerDegradeReasonEnums.UNSUPPORTED_EXPRESSION);
            return null;
        }

        @Override
        public <S> Void visit(IsBooleanExpression isBooleanExpression, S context) {
            markLossy(GXMyBatisListenerDegradeReasonEnums.UNSUPPORTED_EXPRESSION);
            return null;
        }

        @Override
        public <S> Void visit(XorExpression xorExpression, S context) {
            markLossy(GXMyBatisListenerDegradeReasonEnums.UNSUPPORTED_EXPRESSION);
            return null;
        }

        /**
         * Default-deny for expression nodes the visitor does not handle structurally. Whatever reaches
         * this hook cannot be represented as a field/operator/value triple, so the payload degrades
         * instead of silently dropping the condition (FR-009/FR-010).
         */
        @Override
        protected <S> Void applyExpression(Expression expression, S context) {
            markLossy(GXMyBatisListenerDegradeReasonEnums.UNSUPPORTED_EXPRESSION);
            return null;
        }

        @Override
        public <S> Void visit(LikeExpression likeExpression, S context) {
            // jsqlparser keeps the negation out of getStringExpression(), which is always "LIKE",
            // so the generic binary handler would publish "name NOT LIKE ?" as "name LIKE ?"
            // (FR-009/FR-010 require the payload to degrade instead of inverting the condition).
            if (likeExpression.isNot()) {
                markLossy(GXMyBatisListenerDegradeReasonEnums.NOT_EXPRESSION);
                return null;
            }
            Operand right = parseOperand(likeExpression.getRightExpression());
            if (right == null) {
                markLossy(GXMyBatisListenerDegradeReasonEnums.UNSUPPORTED_EXPRESSION);
                return null;
            }
            appendToken(likeExpression.getLeftExpression(), likeExpression.getStringExpression(),
                    List.of(right), false);
            return null;
        }

        @Override
        protected <S> Void visitBinaryExpression(BinaryExpression binaryExpression, S context) {
            Operand right = parseOperand(binaryExpression.getRightExpression());
            if (right == null) {
                markLossy(GXMyBatisListenerDegradeReasonEnums.UNSUPPORTED_EXPRESSION);
                return null;
            }
            appendToken(binaryExpression.getLeftExpression(), binaryExpression.getStringExpression(),
                    List.of(right), false);
            return null;
        }

        @Override
        public <S> Void visit(ExpressionList<? extends Expression> expressionList, S context) {
            if (expressionList == null || expressionList.isEmpty()) {
                return null;
            }
            for (Expression item : expressionList) {
                if (item != null) {
                    item.accept(this, context);
                }
            }
            return null;
        }

        /**
         * Accepts only a direct parameter placeholder or a simple literal as a value operand; a
         * subquery, function or nested expression would make the structured field/value pair false, so
         * it returns {@code null} and forces the caller to degrade.
         */
        private @Nullable Operand parseOperand(@Nullable Expression expression) {
            if (expression == null) {
                return null;
            }
            try {
                if (expression instanceof JdbcParameter) {
                    return Operand.parameterOperand();
                }
                if (expression instanceof StringValue value) {
                    return value.getValue() == null ? null : Operand.literalOperand(value.getValue());
                }
                if (expression instanceof LongValue value) {
                    return Operand.literalOperand(value.getValue());
                }
                if (expression instanceof DoubleValue value) {
                    return Operand.literalOperand(value.getValue());
                }
                if (expression instanceof BooleanValue value) {
                    return Operand.literalOperand(value.getValue());
                }
                if (expression instanceof DateValue value) {
                    return Operand.literalOperand(value.getValue());
                }
                if (expression instanceof TimeValue value) {
                    return Operand.literalOperand(value.getValue());
                }
                if (expression instanceof TimestampValue value) {
                    return Operand.literalOperand(value.getValue());
                }
                if (expression instanceof SignedExpression signed) {
                    Operand inner = parseOperand(signed.getExpression());
                    if (inner == null || inner.parameter() || !(inner.literalValue() instanceof Number number)) {
                        return null;
                    }
                    if (signed.getSign() == '+') {
                        return inner;
                    }
                    if (signed.getSign() != '-') {
                        return null;
                    }
                    if (number instanceof Long longValue) {
                        return Operand.literalOperand(-longValue);
                    }
                    if (number instanceof Double doubleValue) {
                        return Operand.literalOperand(-doubleValue);
                    }
                    return null;
                }
                return null;
            } catch (RuntimeException exception) {
                return null;
            }
        }

        private void appendToken(Expression leftExpression, String operator, List<Operand> operands,
                                 boolean listValue) {
            if (!(leftExpression instanceof Column column)) {
                markLossy(GXMyBatisListenerDegradeReasonEnums.NON_COLUMN_LEFT);
                return;
            }
            String field = CharSequenceUtil.toCamelCase(column.getColumnName());
            if (conditionTokens.stream().anyMatch(token -> CharSequenceUtil.equals(token.field(), field))) {
                markLossy(GXMyBatisListenerDegradeReasonEnums.DUPLICATE_FIELD);
            }
            conditionTokens.add(new ConditionToken(field, operator, List.copyOf(operands), listValue));
        }

        private void markLossy(GXMyBatisListenerDegradeReasonEnums reason) {
            lossless = false;
            if (!degradeReasons.contains(reason)) {
                degradeReasons.add(reason);
            }
        }

        private ConditionParseResult toResult() {
            return new ConditionParseResult(List.copyOf(conditionTokens), lossless, List.copyOf(degradeReasons));
        }
    }
}

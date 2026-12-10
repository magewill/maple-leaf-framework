package cn.maple.core.datasource.util;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.lang.Dict;
import cn.maple.core.framework.constant.GXBuilderConstant;
import cn.maple.core.framework.dto.inner.condition.GXCondition;
import cn.maple.core.framework.dto.inner.condition.GXConditionEQ;
import cn.maple.core.framework.dto.inner.condition.GXConditionGE;
import cn.maple.core.framework.dto.inner.condition.GXConditionGT;
import cn.maple.core.framework.dto.inner.condition.GXConditionIn;
import cn.maple.core.framework.dto.inner.condition.GXConditionIsNULL;
import cn.maple.core.framework.dto.inner.condition.GXConditionIsNotNULL;
import cn.maple.core.framework.dto.inner.condition.GXConditionJsonEQ;
import cn.maple.core.framework.dto.inner.condition.GXConditionLE;
import cn.maple.core.framework.dto.inner.condition.GXConditionLT;
import cn.maple.core.framework.dto.inner.condition.GXConditionLikeFull;
import cn.maple.core.framework.dto.inner.condition.GXConditionLikeLeft;
import cn.maple.core.framework.dto.inner.condition.GXConditionNotIn;
import cn.maple.core.framework.dto.inner.condition.GXConditionRaw;
import cn.maple.core.framework.dto.inner.condition.GXConditionStrEQ;
import cn.maple.core.framework.dto.inner.condition.GXConditionStrNE;
import cn.maple.core.framework.exception.GXBusinessException;
import cn.maple.core.framework.exception.GXSqlInjectionException;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import org.apache.ibatis.jdbc.SQL;
import org.junit.jupiter.api.Test;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GXDBCommonUtilsTest {
    @Test
    void assemblyUpdateWrapperSupportsNullConditions() {
        UpdateWrapper<Object> wrapper = assertDoesNotThrow(() -> GXDBCommonUtils.assemblyUpdateWrapper(CollUtil.newArrayList(
                null,
                new GXConditionIsNULL("user", "deletedAt"),
                new GXConditionIsNotNULL("user", "createdAt")
        )));

        String sqlSegment = wrapper.getSqlSegment();
        assertTrue(sqlSegment.contains("deleted_at IS NULL"), sqlSegment);
        assertTrue(sqlSegment.contains("created_at IS NOT NULL"), sqlSegment);
    }

    @Test
    void assemblyUpdateWrapperAppliesRawConditions() {
        UpdateWrapper<Object> wrapper = assertDoesNotThrow(() -> GXDBCommonUtils.assemblyUpdateWrapper(CollUtil.newArrayList(
                new GXConditionRaw("1 = 1"),
                new GXConditionEQ("user", "id", 1)
        )));

        String sqlSegment = wrapper.getSqlSegment();
        assertTrue(sqlSegment.contains("1 = 1"), sqlSegment);
        assertTrue(sqlSegment.contains("id ="), sqlSegment);
    }

    @Test
    void assemblyUpdateWrapperRejectsNullValueForNormalCondition() {
        assertThrows(GXBusinessException.class,
                () -> GXDBCommonUtils.assemblyUpdateWrapper(CollUtil.newArrayList(new GXConditionEQ("user", "nickname", null))));
    }

    @Test
    void assemblyUpdateWrapperBindsStringConditionAsBoundParameter() {
        UpdateWrapper<Object> wrapper = GXDBCommonUtils.assemblyUpdateWrapper(List.of(
                new GXConditionStrEQ("user", "name", "O'Reilly")));

        assertTrue(wrapper.getSqlSegment().contains("(name = "), wrapper.getSqlSegment());
        assertTrue(wrapper.getParamNameValuePairs().containsValue("O'Reilly"),
                wrapper.getParamNameValuePairs().toString());
    }

    @Test
    void assemblyUpdateWrapperBindsInConditionAsCollection() {
        Set<Number> ids = new LinkedHashSet<>(List.of(3, 7));
        UpdateWrapper<Object> wrapper = GXDBCommonUtils.assemblyUpdateWrapper(List.of(
                new GXConditionIn("user", "id", ids)));

        String sqlSegment = wrapper.getSqlSegment();
        assertTrue(sqlSegment.contains("id IN ("), sqlSegment);
        assertFalse(sqlSegment.contains("NOT IN"), sqlSegment);
        Collection<Object> values = wrapper.getParamNameValuePairs().values();
        assertTrue(values.contains(3) && values.contains(7), values.toString());
    }

    @Test
    void assemblyUpdateWrapperBindsNotInAsNegatedPredicate() {
        Set<Number> ids = new LinkedHashSet<>(List.of(3, 7));
        UpdateWrapper<Object> wrapper = GXDBCommonUtils.assemblyUpdateWrapper(List.of(
                new GXConditionNotIn("user", "id", ids)));

        assertTrue(wrapper.getSqlSegment().contains("NOT IN"), wrapper.getSqlSegment());
    }

    @Test
    void assemblyUpdateWrapperMapsEveryComparisonOperator() {
        assertOperatorCondition("status", new GXConditionStrNE("u", "status", "x"), "!=", "<>");
        assertOperatorCondition("score", new GXConditionGE("u", "score", 10), ">=", ">=");
        assertOperatorCondition("score", new GXConditionGT("u", "score", 10), ">", ">");
        assertOperatorCondition("score", new GXConditionLE("u", "score", 10), "<=", "<=");
        assertOperatorCondition("score", new GXConditionLT("u", "score", 10), "<", "<");
    }

    private static void assertOperatorCondition(String column, GXCondition<?> condition,
                                                String expectedOperator, String expectedSqlOperator) {
        UpdateWrapper<Object> wrapper = GXDBCommonUtils.assemblyUpdateWrapper(List.of(condition));

        String sqlSegment = wrapper.getSqlSegment();
        assertTrue(sqlSegment.contains(column + " " + expectedSqlOperator), sqlSegment);
        assertTrue(wrapper.getParamNameValuePairs().containsValue(condition.getFieldValue()),
                expectedOperator + " -> " + wrapper.getParamNameValuePairs());
    }

    @Test
    void assemblyUpdateWrapperSkipsConditionItCannotExpressInsteadOfBindingIt() {
        UpdateWrapper<Object> wrapper = GXDBCommonUtils.assemblyUpdateWrapper(List.of(
                new GXConditionLikeFull("user", "name", "ops")));

        assertEquals("", wrapper.getSqlSegment(), wrapper.getSqlSegment());
    }

    /**
     * {@code GXConditionJsonEQ} renders {@code JSON_VALUE(column, path) = 'value'} and its
     * {@code getFieldValue()} is a quoted SQL literal, so binding it to the raw column would produce
     * {@code column = '''value'''}. It must be skipped, not bound to {@code column}.
     */
    @Test
    void assemblyUpdateWrapperSkipsJsonConditionInsteadOfBindingQuotedLiteral() {
        UpdateWrapper<Object> wrapper = GXDBCommonUtils.assemblyUpdateWrapper(List.of(
                new GXConditionJsonEQ("user", "extra", "status", "active")));

        assertEquals("", wrapper.getSqlSegment(), wrapper.getSqlSegment());
    }

    /**
     * Guards the literal rendering of {@code getFieldOriginalValue()}. It exists for SQL text
     * composition and must keep its escaping; {@code assemblyUpdateWrapper} is the only consumer that
     * needed a bindable value and it now uses {@code getFieldValue()} instead.
     */
    @Test
    void fieldOriginalValueKeepsRenderingEscapedSqlLiterals() {
        // Same-value single quotes are escaped as '' and, because the result contains them, wrapped
        // in double quotes instead of single quotes (GXConditionStrEQ keeps the escaping).
        assertEquals("\"O''Reilly\"", new GXConditionStrEQ("u", "name", "O'Reilly").getFieldOriginalValue());
        assertEquals("'%ops%'", new GXConditionLikeFull("u", "name", "ops").getFieldOriginalValue());
        assertEquals("'%ops'", new GXConditionLikeLeft("u", "name", "ops").getFieldOriginalValue());
        assertEquals("(3,7)", new GXConditionIn("u", "id", new LinkedHashSet<>(List.of(3, 7))).getFieldOriginalValue());
    }

    @Test
    void checkSQLInjectionDoesNotSwallowFallbackDetection() {
        assertThrows(GXSqlInjectionException.class,
                () -> GXDBCommonUtils.checkSQLInjection("select * from users", "test", true));
    }

    @Test
    void addSearchConditionIgnoresNullSourceData() {
        Dict request = Dict.create().set(GXBuilderConstant.SEARCH_CONDITION_NAME, Dict.create().set("name", "alice"));

        Dict result = GXDBCommonUtils.addSearchCondition(request, null, false);

        assertEquals("alice", result.getStr("name"));
    }

    @Test
    void utilMethodsRejectNullInputsWithBusinessException() {
        assertThrows(GXBusinessException.class, () -> GXDBCommonUtils.addSearchCondition(null, "name", "alice", false));
        assertThrows(GXBusinessException.class, () -> GXDBCommonUtils.convertPageToPaginationResDto(null));

        Set<Object> values = new LinkedHashSet<>();
        values.add(null);
        assertThrows(GXBusinessException.class, () -> GXDBCommonUtils.generateJSONSearchExpression("tags", "$", values));
    }

    @Test
    void assemblySqlObjectConditionRendersNullAsIsNull() {
        SQL sql = new SQL().SELECT("*").FROM("user");

        GXDBCommonUtils.assemblySqlObjectCondition(sql, Dict.create().set("deleted_at", null));

        assertTrue(sql.toString().contains("deleted_at IS NULL"), sql.toString());
    }

    @Test
    void safeIdentifierHelpersRejectStructuralText() {
        assertThrows(GXSqlInjectionException.class, () -> GXDBCommonUtils.safeTableName("user account"));
        assertThrows(GXSqlInjectionException.class, () -> GXDBCommonUtils.safeTableAlias("tenant.user"));
        assertThrows(GXSqlInjectionException.class, () -> GXDBCommonUtils.safeColumnName("user name"));

        assertEquals("tenant.user", GXDBCommonUtils.safeTableName("tenant.user"));
        assertEquals("u", GXDBCommonUtils.safeTableAlias("u"));
        assertEquals("u.name", GXDBCommonUtils.safeColumnName("u.name"));
    }
}

package cn.maple.core.framework.api;

import cn.hutool.json.JSONUtil;
import cn.maple.core.framework.api.dto.req.GXBaseApiReqDto;
import cn.maple.core.framework.api.dto.req.GXHttpQueryParamApiReqDto;
import cn.maple.core.framework.api.dto.req.GXRpcQueryParamApiReqDto;
import cn.maple.core.framework.api.dto.req.GXUpdateFieldRequest;
import cn.maple.core.framework.api.dto.res.GXBaseApiResDto;
import cn.maple.core.framework.api.dto.res.GXHttpInvokerApiErrorResDto;
import cn.maple.core.framework.constant.GXCommonConstant;
import cn.maple.core.framework.dto.inner.field.GXUpdateStrField;
import com.google.common.collect.HashBasedTable;
import org.junit.jupiter.api.Test;

import java.io.Serializable;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GXApiDtoTest {
    @Test
    void rpcQueryParamDefaultsAndCoreFieldCompatibility() {
        GXRpcQueryParamApiReqDto dto = new GXRpcQueryParamApiReqDto();

        assertEquals(GXCommonConstant.DEFAULT_CURRENT_PAGE, dto.getPage());
        assertEquals(GXCommonConstant.DEFAULT_PAGE_SIZE, dto.getPageSize());
        assertFalse(dto.isIgnoreDataFilter());
        assertNull(dto.getTableName());
        assertNull(dto.getTableNameAlias());
        assertNull(dto.getCondition());
        assertNull(dto.getColumns());
        assertNull(dto.getOrderByField());
        assertNull(dto.getGroupByField());
        assertNull(dto.getMethodName());
        assertNull(dto.getHaving());
        assertNull(dto.getCopyOptions());
        assertNull(dto.getLimit());
        assertNull(dto.getJoins());
        assertNull(dto.getExtraData());
        assertNull(dto.getRawSQL());
        assertInstanceOf(Serializable.class, dto);

        dto.setIgnoreDataFilter(true);
        dto.setTableName("t_user");
        dto.setTableNameAlias("u");
        dto.setPage(3);
        dto.setPageSize(50);
        dto.setColumns(Set.of("id"));
        dto.setRawSQL("select id from t_user");

        assertTrue(dto.isIgnoreDataFilter());
        assertEquals("t_user", dto.getTableName());
        assertEquals("u", dto.getTableNameAlias());
        assertEquals(3, dto.getPage());
        assertEquals(50, dto.getPageSize());
        assertEquals(Set.of("id"), dto.getColumns());
        assertEquals("select id from t_user", dto.getRawSQL());
    }

    @Test
    void httpQueryParamCarriesConditionTableAndUpdateFields() {
        GXHttpQueryParamApiReqDto dto = new GXHttpQueryParamApiReqDto();
        assertNull(dto.getTableName());
        assertNull(dto.getConditionLst());
        assertNull(dto.getUpdateFieldLst());
        assertNull(dto.getColumns());
        assertNull(dto.getColumn());
        assertInstanceOf(Serializable.class, dto);

        HashBasedTable<String, String, Object> conditionTable = HashBasedTable.create();
        conditionTable.put("id", "=", 1);
        GXUpdateFieldRequest updateField = new GXUpdateFieldRequest("t_user", "name", GXUpdateStrField.class.getName(), "alpha");
        dto.setTableName("t_user");
        dto.setConditionLst(conditionTable);
        dto.setUpdateFieldLst(List.of(updateField));
        dto.setColumns(Set.of("id", "name"));
        dto.setColumn("name");

        assertEquals("t_user", dto.getTableName());
        assertEquals(1, dto.getConditionLst().size());
        assertEquals("alpha", dto.getUpdateFieldLst().getFirst().value());
        assertEquals(Set.of("id", "name"), dto.getColumns());
        assertEquals("name", dto.getColumn());
    }

    @Test
    void httpInvokerErrorResponseJsonRoundTripKeepsCoreFields() {
        GXHttpInvokerApiErrorResDto dto = new GXHttpInvokerApiErrorResDto();
        dto.setTimestamp("2026-12-26 10:00:00");
        dto.setStatus(401);
        dto.setCode(401);
        dto.setMessage("token invalid");
        dto.setPath("/api/test");

        String json = JSONUtil.toJsonStr(dto);
        GXHttpInvokerApiErrorResDto parsed = JSONUtil.toBean(json, GXHttpInvokerApiErrorResDto.class);

        assertEquals("2026-12-26 10:00:00", parsed.getTimestamp());
        assertEquals(401, parsed.getStatus());
        assertEquals(401, parsed.getCode());
        assertEquals("token invalid", parsed.getMessage());
        assertEquals("/api/test", parsed.getPath());
        assertInstanceOf(GXBaseApiResDto.class, parsed);
    }

    @Test
    void updateFieldRequestExposesRecordComponents() {
        GXUpdateFieldRequest request = new GXUpdateFieldRequest("t_user", "name", GXUpdateStrField.class.getName(), null);

        assertEquals("t_user", request.tableName());
        assertEquals("name", request.fieldName());
        assertEquals(GXUpdateStrField.class.getName(), request.className());
        assertNull(request.value());
        assertInstanceOf(Serializable.class, request);
        assertInstanceOf(GXBaseApiReqDto.class, new GXBaseApiReqDto());
    }
}

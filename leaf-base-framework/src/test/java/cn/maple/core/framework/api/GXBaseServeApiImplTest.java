package cn.maple.core.framework.api;

import cn.hutool.core.bean.copier.CopyOptions;
import cn.hutool.core.lang.Dict;
import cn.maple.core.framework.api.dto.req.GXBaseApiReqDto;
import cn.maple.core.framework.api.dto.res.GXBaseApiResDto;
import cn.maple.core.framework.constant.GXBuilderConstant;
import cn.maple.core.framework.dto.inner.GXBaseQueryParamInnerDto;
import cn.maple.core.framework.dto.inner.condition.GXCondition;
import cn.maple.core.framework.dto.inner.condition.GXConditionEQ;
import cn.maple.core.framework.dto.protocol.req.GXQueryParamReqProtocol;
import cn.maple.core.framework.dto.req.GXBaseReqDto;
import cn.maple.core.framework.dto.res.GXPaginationResDto;
import cn.maple.core.framework.exception.GXBeanValidateException;
import cn.maple.core.framework.exception.GXBusinessException;
import cn.maple.core.framework.exception.GXConvertException;
import cn.maple.core.framework.service.GXBusinessService;
import cn.maple.core.framework.util.GXSpringContextUtils;
import com.google.common.collect.HashBasedTable;
import com.google.common.collect.Table;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GXBaseServeApiImplTest {
    private final TestApi api = new TestApi();

    @AfterEach
    void tearDown() {
        GXBaseServeApiImpl.STATIC_SERVE_SERVICE_CLASS_MAP.clear();
        GXBaseServeApiImpl.DYNAMIC_SERVE_SERVICE_CLASS_THREAD_LOCAL.remove();
    }

    @Test
    void dynamicBindSurvivesInternalTableNameLookupAndIsClearedAfterCall() {
        StaticService staticService = new StaticService();
        DynamicService dynamicService = new DynamicService();
        api.staticBindServeServiceClass(StaticService.class);

        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class)) {
            springContext.when(() -> GXSpringContextUtils.getBean(StaticService.class)).thenReturn(staticService);
            springContext.when(() -> GXSpringContextUtils.getBean(DynamicService.class)).thenReturn(dynamicService);

            List<TestResDto> dynamicResult = api.callBindTargetServeSericeClass(DynamicService.class)
                    .findByCondition(null, TestResDto.class);
            List<TestResDto> staticResult = api.findByCondition(null, TestResDto.class);

            assertEquals("dynamic", dynamicResult.getFirst().getName());
            assertEquals("static", staticResult.getFirst().getName());
            assertEquals(StaticService.class, api.getServeServiceClass());
        }
    }

    @Test
    void paginateFillsDefaultTableNameAndConvertsRecords() {
        StaticService staticService = new StaticService();
        api.staticBindServeServiceClass(StaticService.class);

        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class)) {
            springContext.when(() -> GXSpringContextUtils.getBean(StaticService.class)).thenReturn(staticService);

            GXPaginationResDto<TestResDto> result = api.paginate(new GXQueryParamReqProtocol(), TestResDto.class);

            assertNotNull(result);
            assertEquals("static_table", staticService.lastPaginateParam.getTableName());
            assertEquals(1, result.getRecords().size());
            assertEquals("page", result.getRecords().getFirst().getName());
        }
    }

    @Test
    void aggregateMethodsUseSafeDefaultsForNullOrConvertibleResults() {
        StaticService staticService = new StaticService();
        api.staticBindServeServiceClass(StaticService.class);

        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class)) {
            springContext.when(() -> GXSpringContextUtils.getBean(StaticService.class)).thenReturn(staticService);

            assertEquals(2, api.deleteCondition(null));
            assertEquals(3, api.deleteSoftCondition(null));
            assertEquals(4, api.updateFieldByCondition(Collections.emptyList(), null));
            assertEquals(true, api.checkRecordIsExists(null));
            assertEquals(5L, api.count(null));
            assertEquals("field", api.findSingleFieldByCondition(null, "name", String.class));
        }
    }

    @Test
    void callMethodCleansDynamicBindingAfterDirectInvocation() {
        StaticService staticService = new StaticService();
        DynamicService dynamicService = new DynamicService();
        api.staticBindServeServiceClass(StaticService.class);

        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class)) {
            springContext.when(() -> GXSpringContextUtils.getBean(StaticService.class)).thenReturn(staticService);
            springContext.when(() -> GXSpringContextUtils.getBean(DynamicService.class)).thenReturn(dynamicService);

            Object tableName = api.callBindTargetServeSericeClass(DynamicService.class).callMethod("getTableName");

            assertEquals("dynamic_table", tableName);
            assertEquals(StaticService.class, api.getServeServiceClass());
        }
    }

    @Test
    void callMethodReturnsNullWhenMethodIsMissing() {
        StaticService staticService = new StaticService();
        api.staticBindServeServiceClass(StaticService.class);

        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class)) {
            springContext.when(() -> GXSpringContextUtils.getBean(StaticService.class)).thenReturn(staticService);

            assertNull(api.callMethod("missingMethod"));
        }
    }

    @Test
    void serviceInvocationFailuresPropagateInsteadOfDegradingToDefaults() {
        FailingService failingService = new FailingService();
        api.staticBindServeServiceClass(FailingService.class);

        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class)) {
            springContext.when(() -> GXSpringContextUtils.getBean(FailingService.class)).thenReturn(failingService);

            GXBusinessException queryError = assertThrows(GXBusinessException.class,
                    () -> api.findByCondition(null, TestResDto.class));
            assertTrue(queryError.getMessage().contains("query failed"));
            assertThrows(GXBeanValidateException.class, () -> api.findOneByCondition(null, TestResDto.class));
            assertThrows(GXBusinessException.class, () -> api.deleteCondition(null));
            assertThrows(GXBusinessException.class, () -> api.deleteSoftCondition(null));
            assertThrows(GXBusinessException.class, () -> api.updateFieldByCondition(Collections.emptyList(), null));
            assertThrows(GXBusinessException.class, () -> api.count(null));
            assertThrows(GXBusinessException.class, () -> api.updateOrCreate(new GXBaseApiReqDto(), HashBasedTable.create(), CopyOptions.create()));
            assertThrows(GXBusinessException.class, () -> api.paginate(new GXQueryParamReqProtocol(), TestResDto.class));
        }
    }

    @Test
    void dynamicBindingIsClearedWhenInvocationFails() {
        StaticService staticService = new StaticService();
        FailingService failingService = new FailingService();
        api.staticBindServeServiceClass(StaticService.class);

        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class)) {
            springContext.when(() -> GXSpringContextUtils.getBean(StaticService.class)).thenReturn(staticService);
            springContext.when(() -> GXSpringContextUtils.getBean(FailingService.class)).thenReturn(failingService);

            assertThrows(GXBusinessException.class,
                    () -> api.callBindTargetServeSericeClass(FailingService.class).findByCondition(null, TestResDto.class));
            assertEquals(StaticService.class, api.getServeServiceClass());
        }
    }

    @Test
    void findOneByConditionUsesSameCopyStrategyAsListQuery() {
        EnumBackedService service = new EnumBackedService();
        api.staticBindServeServiceClass(EnumBackedService.class);

        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class)) {
            springContext.when(() -> GXSpringContextUtils.getBean(EnumBackedService.class)).thenReturn(service);

            List<EnumTargetResDto> list = api.findByCondition(null, EnumTargetResDto.class);
            assertEquals(1, list.size());
            assertEquals(LabeledStatus.ENABLED, list.getFirst().getStatus());

            EnumTargetResDto one = api.findOneByCondition(null, EnumTargetResDto.class);
            assertNotNull(one);
            assertEquals(LabeledStatus.ENABLED, one.getStatus());
        }
    }

    @Test
    void findFieldByConditionConvertsElementsAndRejectsNonCollectionResult() {
        StaticService staticService = new StaticService();
        api.staticBindServeServiceClass(StaticService.class);

        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class)) {
            springContext.when(() -> GXSpringContextUtils.getBean(StaticService.class)).thenReturn(staticService);
            assertEquals(List.of("a", "b"), api.findFieldByCondition(null, null, String.class));
        }

        FieldService dtoFieldService = new FieldService(List.of(Dict.create().set("name", "x")));
        api.staticBindServeServiceClass(FieldService.class);
        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class)) {
            springContext.when(() -> GXSpringContextUtils.getBean(FieldService.class)).thenReturn(dtoFieldService);
            List<TestResDto> fields = api.findFieldByCondition(null, null, TestResDto.class);
            assertEquals(1, fields.size());
            assertEquals("x", fields.getFirst().getName());
        }

        FieldService nonCollectionService = new FieldService("not-a-collection");
        api.staticBindServeServiceClass(FieldService.class);
        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class)) {
            springContext.when(() -> GXSpringContextUtils.getBean(FieldService.class)).thenReturn(nonCollectionService);
            assertTrue(api.findFieldByCondition(null, null, String.class).isEmpty());
        }
    }

    @Test
    void fieldConversionsPropagateFrameworkConvertException() {
        FieldService badFieldService = new FieldService(List.of("not-a-number"));
        api.staticBindServeServiceClass(FieldService.class);

        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class)) {
            springContext.when(() -> GXSpringContextUtils.getBean(FieldService.class)).thenReturn(badFieldService);
            assertThrows(GXConvertException.class, () -> api.findFieldByCondition(null, null, Integer.class));
        }

        BadSingleFieldService badSingleFieldService = new BadSingleFieldService();
        api.staticBindServeServiceClass(BadSingleFieldService.class);
        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class)) {
            springContext.when(() -> GXSpringContextUtils.getBean(BadSingleFieldService.class)).thenReturn(badSingleFieldService);
            assertThrows(GXConvertException.class, () -> api.findSingleFieldByCondition(null, "amount", Integer.class));
        }
    }

    @Test
    void findByConditionWithOrderFieldToleratesServiceWithoutTableName() {
        NoTableNameService service = new NoTableNameService();
        api.staticBindServeServiceClass(NoTableNameService.class);
        HashBasedTable<String, String, Object> condition = HashBasedTable.create();
        condition.put("id", GXBuilderConstant.EQ, 12);

        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class)) {
            springContext.when(() -> GXSpringContextUtils.getBean(NoTableNameService.class)).thenReturn(service);

            List<TestResDto> result = api.findByCondition(condition, Map.of("id", "desc"), TestResDto.class);

            assertEquals(1, result.size());
            assertEquals("ordered", result.getFirst().getName());
            assertEquals(1, service.lastCondition.size());
            assertNull(service.lastCondition.getFirst().getTableNameAlias());
            assertEquals(Map.of("id", "desc"), service.lastOrderField);
        }
    }

    @Test
    void paginateBuildsNewResultPreservesMetadataAndInnerDefaults() {
        EnumSourceResDto source = new EnumSourceResDto();
        source.setStatus("a-code");
        GXPaginationResDto<EnumSourceResDto> page = new GXPaginationResDto<>(List.of(source), 7L, 3L, 5L, 2L);
        PaginatingService service = new PaginatingService(page);
        api.staticBindServeServiceClass(PaginatingService.class);
        GXQueryParamReqProtocol protocol = new GXQueryParamReqProtocol();
        protocol.setPage(2);
        protocol.setPageSize(20);
        protocol.setColumns(new LinkedHashSet<>(List.of("id", "status")));
        protocol.setOrderByField(new LinkedHashMap<>(Map.of("id", "desc")));
        protocol.setGroupByField(new LinkedHashSet<>(List.of("status")));
        protocol.setCondition(List.of(new GXConditionEQ("enum_table", "id", 9)));
        protocol.setExtraData(Dict.create().set("k", "v"));

        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class)) {
            springContext.when(() -> GXSpringContextUtils.getBean(PaginatingService.class)).thenReturn(service);

            GXPaginationResDto<EnumTargetResDto> result = api.paginate(protocol, EnumTargetResDto.class);

            assertNotNull(result);
            assertNotSame(page, result);
            assertEquals(7L, result.getTotal());
            assertEquals(3L, result.getPages());
            assertEquals(5L, result.getPageSize());
            assertEquals(2L, result.getCurrentPage());
            assertEquals(LabeledStatus.ENABLED, result.getRecords().getFirst().getStatus());
            assertEquals(1, page.getRecords().size());
            assertInstanceOf(EnumSourceResDto.class, page.getRecords().getFirst());

            GXBaseQueryParamInnerDto captured = service.captured;
            assertNotNull(captured);
            assertEquals("enum_table", captured.getTableName());
            assertEquals(2, captured.getPage());
            assertEquals(20, captured.getPageSize());
            assertEquals(Set.of("id", "status"), captured.getColumns());
            assertEquals(Map.of("id", "desc"), captured.getOrderByField());
            assertEquals(Set.of("status"), captured.getGroupByField());
            assertEquals(1, captured.getCondition().size());
            assertEquals(Dict.create().set("k", "v"), captured.getExtraData());
            assertTrue(captured.isPaginateCount());
            assertNotNull(captured.getParamMap());

            assertNull(api.paginate(null, EnumTargetResDto.class));
        }
    }

    @Test
    void findByIdQueriesByIdConditionAndRejectsNullId() {
        StaticService staticService = new StaticService();
        api.staticBindServeServiceClass(StaticService.class);

        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class)) {
            springContext.when(() -> GXSpringContextUtils.getBean(StaticService.class)).thenReturn(staticService);

            TestResDto dto = api.findById(9L, TestResDto.class);

            assertNotNull(dto);
            assertEquals("one", dto.getName());
            assertEquals(1, staticService.lastFindOneConditions.size());
            GXCondition<?> condition = staticService.lastFindOneConditions.getFirst();
            assertEquals("static_table", condition.getTableNameAlias());
            assertEquals("id", condition.getFieldExpression());
            assertThrows(NullPointerException.class, () -> api.findById(null, TestResDto.class));
        }
    }

    @Test
    void updateOrCreateOverloadsDelegateAndValidateArguments() {
        StaticService staticService = new StaticService();
        api.staticBindServeServiceClass(StaticService.class);
        GXBaseApiReqDto req = new GXBaseApiReqDto();
        HashBasedTable<String, String, Object> condition = HashBasedTable.create();
        condition.put("id", GXBuilderConstant.EQ, 3);
        CopyOptions options = CopyOptions.create();

        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class)) {
            springContext.when(() -> GXSpringContextUtils.getBean(StaticService.class)).thenReturn(staticService);

            Object created = api.updateOrCreate(req, condition, options);
            assertEquals(88L, created);
            assertSame(req, staticService.lastUpdateRequest);
            assertEquals(1, staticService.lastUpdateConditions.size());
            assertSame(options, staticService.lastUpdateCopyOptions);

            Object createdWithOptions = api.updateOrCreate(req, options);
            assertEquals(88L, createdWithOptions);
            assertTrue(staticService.lastUpdateConditions.isEmpty());

            assertEquals(88L, (Object) api.updateOrCreate(req));
            assertTrue(staticService.lastUpdateConditions.isEmpty());
            assertNotNull(staticService.lastUpdateCopyOptions);

            assertThrows(NullPointerException.class, () -> api.updateOrCreate(null));
            assertThrows(NullPointerException.class, () -> api.updateOrCreate(req, (CopyOptions) null));
        }
    }

    @Test
    void findSingleFieldRejectsBlankColumnAndNullColumn() {
        StaticService staticService = new StaticService();
        api.staticBindServeServiceClass(StaticService.class);

        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class)) {
            springContext.when(() -> GXSpringContextUtils.getBean(StaticService.class)).thenReturn(staticService);

            assertThrows(IllegalArgumentException.class, () -> api.findSingleFieldByCondition(null, "   ", String.class));
            assertThrows(NullPointerException.class, () -> api.findSingleFieldByCondition(null, null, String.class));
        }
    }

    @Test
    void staticBindingIsKeyedByBinaryClassNameSoSameSimpleNameDoesNotCollide() {
        HolderA.SameNameApi apiA = new HolderA.SameNameApi();
        HolderB.SameNameApi apiB = new HolderB.SameNameApi();
        StaticService serviceA = new StaticService();
        OtherTableService serviceB = new OtherTableService();
        apiA.staticBindServeServiceClass(StaticService.class);
        apiB.staticBindServeServiceClass(OtherTableService.class);

        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class)) {
            springContext.when(() -> GXSpringContextUtils.getBean(StaticService.class)).thenReturn(serviceA);
            springContext.when(() -> GXSpringContextUtils.getBean(OtherTableService.class)).thenReturn(serviceB);

            assertEquals("static_table", apiA.callMethod("getTableName"));
            assertEquals("other_table", apiB.callMethod("getTableName"));
        }
    }

    @Test
    void convertTableConditionUsesBoundTableAliasAndCleansDynamicBinding() {
        StaticService staticService = new StaticService();
        DynamicService dynamicService = new DynamicService();
        api.staticBindServeServiceClass(StaticService.class);
        HashBasedTable<String, String, Object> condition = HashBasedTable.create();
        condition.put("id", GXBuilderConstant.EQ, 5);

        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class)) {
            springContext.when(() -> GXSpringContextUtils.getBean(StaticService.class)).thenReturn(staticService);
            springContext.when(() -> GXSpringContextUtils.getBean(DynamicService.class)).thenReturn(dynamicService);

            List<GXCondition<?>> staticConditions = api.convertTableConditionToConditionExp(condition);
            assertEquals(1, staticConditions.size());
            assertTrue(staticConditions.getFirst().whereString().startsWith("static_table.id = "));

            List<GXCondition<?>> dynamicConditions = api.callBindTargetServeSericeClass(DynamicService.class)
                    .convertTableConditionToConditionExp(condition);
            assertEquals(1, dynamicConditions.size());
            assertTrue(dynamicConditions.getFirst().whereString().startsWith("dynamic_table.id = "));
            assertEquals(StaticService.class, api.getServeServiceClass());

            assertTrue(api.convertTableConditionToConditionExp("alias_t", condition).getFirst().whereString().startsWith("alias_t.id = "));
            assertTrue(api.convertTableConditionToConditionExp("alias_t", null).isEmpty());
            assertTrue(api.convertTableConditionToConditionExp((Table<String, String, Object>) null).isEmpty());
            assertThrows(NullPointerException.class, () -> api.convertTableConditionToConditionExp(null, condition));
        }
    }

    @Test
    void sourceToTargetConvertsAndHandlesNullSource() {
        assertNull(api.sourceToTarget(null, TestResDto.class));
        TestReqDto req = new TestReqDto();
        req.setName("alpha");

        TestResDto target = api.sourceToTarget(req, TestResDto.class);
        assertNotNull(target);
        assertEquals("alpha", target.getName());

        TestResDto withMethod = api.sourceToTarget(req, TestResDto.class, null, CopyOptions.create(), Dict.create());
        assertNotNull(withMethod);
        assertEquals("alpha", withMethod.getName());
    }

    @Test
    void sourceToTargetUsesDefaultConversionStrategyForGXBaseDataSource() {
        EnumSourceReqDto req = new EnumSourceReqDto();
        req.setStatus("a-code");

        EnumTargetResDto target = api.sourceToTarget(req, EnumTargetResDto.class);

        assertNotNull(target);
        assertEquals(LabeledStatus.ENABLED, target.getStatus());
    }

    enum LabeledStatus {
        ENABLED("a-code");

        private final String code;

        LabeledStatus(String code) {
            this.code = code;
        }

        @Override
        public String toString() {
            return code;
        }
    }

    static class TestApi extends GXBaseServeApiImpl<GXBusinessService> {
    }

    static class StaticService {
        private GXBaseQueryParamInnerDto lastPaginateParam;
        private List<GXCondition<?>> lastFindOneConditions;
        private GXBaseReqDto lastUpdateRequest;
        private List<GXCondition<?>> lastUpdateConditions;
        private CopyOptions lastUpdateCopyOptions;

        public String getTableName() {
            return "static_table";
        }

        public List<Dict> findByCondition(List<GXCondition<?>> condition, Object extraData) {
            return List.of(Dict.create().set("name", "static"));
        }

        public GXPaginationResDto<Dict> paginate(GXBaseQueryParamInnerDto param) {
            lastPaginateParam = param;
            return new GXPaginationResDto<>(List.of(Dict.create().set("name", "page")), 1, 1, 10, 1);
        }

        public Dict findOneByCondition(List<GXCondition<?>> condition, Set<String> columns, Object extraData) {
            lastFindOneConditions = condition;
            return Dict.create().set("name", "one");
        }

        public Integer deleteCondition(List<GXCondition<?>> condition) {
            return 2;
        }

        public String deleteSoftCondition(List<GXCondition<?>> condition) {
            return "3";
        }

        public Long updateFieldByCondition(List<?> updateFields, List<GXCondition<?>> condition) {
            return 4L;
        }

        public Boolean checkRecordIsExists(List<GXCondition<?>> condition) {
            return true;
        }

        public String countByCondition(List<GXCondition<?>> condition) {
            return "5";
        }

        public String findSingleFieldByCondition(List<GXCondition<?>> condition, String column, Class<?> targetClazz) {
            return "field";
        }

        public List<String> findMultiFieldByCondition(List<GXCondition<?>> condition, Set<String> columns, Class<?> targetClazz) {
            return List.of("a", "b");
        }

        public Long updateOrCreate(GXBaseReqDto req, List<GXCondition<?>> condition, CopyOptions copyOptions) {
            lastUpdateRequest = req;
            lastUpdateConditions = condition;
            lastUpdateCopyOptions = copyOptions;
            return 88L;
        }
    }

    static class DynamicService extends StaticService {
        @Override
        public String getTableName() {
            return "dynamic_table";
        }

        @Override
        public List<Dict> findByCondition(List<GXCondition<?>> condition, Object extraData) {
            return List.of(Dict.create().set("name", "dynamic"));
        }
    }

    static class OtherTableService extends StaticService {
        @Override
        public String getTableName() {
            return "other_table";
        }
    }

    static class FailingService extends StaticService {
        @Override
        public List<Dict> findByCondition(List<GXCondition<?>> condition, Object extraData) {
            throw new GXBusinessException("query failed");
        }

        @Override
        public Dict findOneByCondition(List<GXCondition<?>> condition, Set<String> columns, Object extraData) {
            throw new GXBeanValidateException("validate failed", 400);
        }

        @Override
        public Integer deleteCondition(List<GXCondition<?>> condition) {
            throw new GXBusinessException("delete failed");
        }

        @Override
        public String deleteSoftCondition(List<GXCondition<?>> condition) {
            throw new GXBusinessException("soft delete failed");
        }

        @Override
        public Long updateFieldByCondition(List<?> updateFields, List<GXCondition<?>> condition) {
            throw new GXBusinessException("update failed");
        }

        @Override
        public String countByCondition(List<GXCondition<?>> condition) {
            throw new GXBusinessException("count failed");
        }

        @Override
        public Long updateOrCreate(GXBaseReqDto req, List<GXCondition<?>> condition, CopyOptions copyOptions) {
            throw new GXBusinessException("upsert failed");
        }

        @Override
        public GXPaginationResDto<Dict> paginate(GXBaseQueryParamInnerDto param) {
            throw new GXBusinessException("paginate failed");
        }
    }

    static class FieldService {
        private final Object result;

        FieldService(Object result) {
            this.result = result;
        }

        public String getTableName() {
            return "field_table";
        }

        public Object findMultiFieldByCondition(List<GXCondition<?>> condition, Set<String> columns, Class<?> targetClazz) {
            return result;
        }
    }

    static class BadSingleFieldService {
        public String getTableName() {
            return "bad_field_table";
        }

        public String findSingleFieldByCondition(List<GXCondition<?>> condition, String column, Class<?> targetClazz) {
            return "not-a-number";
        }
    }

    static class NoTableNameService {
        private List<GXCondition<?>> lastCondition = new ArrayList<>();
        private Map<String, String> lastOrderField = new LinkedHashMap<>();

        public List<Dict> findByCondition(List<GXCondition<?>> condition, Map<String, String> orderField) {
            lastCondition = condition;
            lastOrderField = orderField;
            return List.of(Dict.create().set("name", "ordered"));
        }
    }

    static class PaginatingService {
        private GXBaseQueryParamInnerDto captured;
        private final GXPaginationResDto<EnumSourceResDto> page;

        PaginatingService(GXPaginationResDto<EnumSourceResDto> page) {
            this.page = page;
        }

        public String getTableName() {
            return "enum_table";
        }

        public GXPaginationResDto<EnumSourceResDto> paginate(GXBaseQueryParamInnerDto param) {
            captured = param;
            return page;
        }
    }

    static class EnumBackedService {
        private final EnumSourceResDto source = new EnumSourceResDto();

        public String getTableName() {
            return "enum_table";
        }

        public List<EnumSourceResDto> findByCondition(List<GXCondition<?>> condition, Object extraData) {
            return List.of(source);
        }

        public EnumSourceResDto findOneByCondition(List<GXCondition<?>> condition, Set<String> columns, Object extraData) {
            return source;
        }
    }

    static class EnumSourceResDto extends GXBaseApiResDto {
        private String status = "a-code";

        public String getStatus() {
            return status;
        }

        public void setStatus(String status) {
            this.status = status;
        }
    }

    static class EnumSourceReqDto extends GXBaseApiReqDto {
        private String status = "a-code";

        public String getStatus() {
            return status;
        }

        public void setStatus(String status) {
            this.status = status;
        }
    }

    static class EnumTargetResDto extends GXBaseApiResDto {
        private LabeledStatus status;

        public LabeledStatus getStatus() {
            return status;
        }

        public void setStatus(LabeledStatus status) {
            this.status = status;
        }
    }

    static class HolderA {
        static class SameNameApi extends GXBaseServeApiImpl<GXBusinessService> {
        }
    }

    static class HolderB {
        static class SameNameApi extends GXBaseServeApiImpl<GXBusinessService> {
        }
    }

    @Data
    @EqualsAndHashCode(callSuper = true)
    static class TestReqDto extends GXBaseApiReqDto {
        private String name;
    }

    @Data
    @EqualsAndHashCode(callSuper = true)
    static class TestResDto extends GXBaseApiResDto {
        private String name;
    }
}

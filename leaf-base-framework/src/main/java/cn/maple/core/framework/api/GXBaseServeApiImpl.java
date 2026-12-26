package cn.maple.core.framework.api;

import cn.hutool.core.bean.copier.CopyOptions;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.lang.Dict;
import cn.hutool.core.text.CharSequenceUtil;
import cn.maple.core.framework.api.dto.req.GXBaseApiReqDto;
import cn.maple.core.framework.api.dto.res.GXBaseApiResDto;
import cn.maple.core.framework.constant.GXBuilderConstant;
import cn.maple.core.framework.dto.inner.GXBaseQueryParamInnerDto;
import cn.maple.core.framework.dto.inner.condition.GXCondition;
import cn.maple.core.framework.dto.inner.field.GXUpdateField;
import cn.maple.core.framework.dto.protocol.req.GXQueryParamReqProtocol;
import cn.maple.core.framework.dto.res.GXPaginationResDto;
import cn.maple.core.framework.exception.GXConvertException;
import cn.maple.core.framework.service.GXBusinessService;
import cn.maple.core.framework.util.GXCommonUtils;
import com.google.common.collect.HashBasedTable;
import com.google.common.collect.Table;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * {@link GXBaseServeApi} 的默认实现：把数据操作反射分派给绑定的服务类。
 *
 * <p>绑定规则：</p>
 * <ul>
 *     <li>静态绑定按当前实例的二进制类名（{@link Class#getName()}）存入 JVM 级静态映射，同一类名后绑定覆盖前绑定；</li>
 *     <li>动态绑定存于 {@link ThreadLocal}，仅对随后的单次 API 操作生效，操作结束（含抛异常）后清理；</li>
 *     <li>服务类未绑定、Spring Bean 缺失或方法不存在时返回 {@code null}/空集合；服务方法真实执行失败或结果转换失败时
 *     异常向上抛出。</li>
 * </ul>
 */
public class GXBaseServeApiImpl<S extends GXBusinessService> implements GXBaseServeApi {
    private static final Logger LOG = LoggerFactory.getLogger(GXBaseServeApiImpl.class);

    protected static final Map<String, Class<?>> STATIC_SERVE_SERVICE_CLASS_MAP = new ConcurrentHashMap<>();

    protected static final ThreadLocal<Class<?>> DYNAMIC_SERVE_SERVICE_CLASS_THREAD_LOCAL = new ThreadLocal<>();

    @Override
    public <R extends GXBaseApiResDto> List<R> findByCondition(@Nullable Table<String, String, Object> condition, Class<R> targetClazz) {
        return findByCondition(condition, targetClazz, Dict.create());
    }

    @Override
    public <R extends GXBaseApiResDto> List<R> findByCondition(@Nullable Table<String, String, Object> condition, @Nullable Map<String, String> orderField, Class<R> targetClazz) {
        return executeWithDynamicBindingCleanup(() -> {
            assertTargetClassNotNull(targetClazz);
            List<GXCondition<?>> conditionList = convertTableConditionWithDefaultTable(condition);
            Object resultList = invokeServeServiceMethod("findByCondition", conditionList, orderField);
            return convertCollectionResult(resultList, targetClazz, null);
        });
    }

    @Override
    public <R extends GXBaseApiResDto> List<R> findByCondition(@Nullable Table<String, String, Object> condition, Class<R> targetClazz, @Nullable Object extraData) {
        return executeWithDynamicBindingCleanup(() -> {
            assertTargetClassNotNull(targetClazz);
            Object resultList = invokeServeServiceMethod("findByCondition", convertTableConditionWithDefaultTable(condition), extraData);
            return convertCollectionResult(resultList, targetClazz, null);
        });
    }

    @Override
    public <E> List<E> findFieldByCondition(@Nullable Table<String, String, Object> condition, @Nullable Set<String> columns, Class<E> targetClazz) {
        return executeWithDynamicBindingCleanup(() -> {
            assertTargetClassNotNull(targetClazz);
            Set<String> queryColumns = defaultColumns(columns);
            List<GXCondition<?>> conditions = convertTableConditionWithDefaultTable(condition);
            Object result = invokeServeServiceMethod("findMultiFieldByCondition", conditions, queryColumns, targetClazz);
            if (Objects.isNull(result)) {
                return Collections.emptyList();
            }
            if (!(result instanceof Collection<?> collection)) {
                LOG.warn("Service result is not a collection: method=findMultiFieldByCondition, resultType={}", result.getClass().getName());
                return Collections.emptyList();
            }
            List<E> fields = new ArrayList<>(collection.size());
            for (Object item : collection) {
                if (Objects.nonNull(item)) {
                    fields.add(convertFieldValue(item, targetClazz));
                }
            }
            return fields;
        });
    }

    @Override
    public <R extends GXBaseApiResDto> @Nullable R findOneByCondition(@Nullable Table<String, String, Object> condition, Class<R> targetClazz) {
        return findOneByCondition(condition, targetClazz, Dict.create());
    }

    @Override
    public <R extends GXBaseApiResDto> @Nullable R findOneByCondition(@Nullable Table<String, String, Object> condition, @Nullable Set<String> columns, Class<R> targetClazz, @Nullable Object extraData) {
        return executeWithDynamicBindingCleanup(() -> {
            assertTargetClassNotNull(targetClazz);
            Set<String> queryColumns = defaultColumns(columns);
            Object result = invokeServeServiceMethod("findOneByCondition", convertTableConditionWithDefaultTable(condition), queryColumns, extraData);
            if (Objects.isNull(result)) {
                return null;
            }
            return GXCommonUtils.convertSourceToTarget(result, targetClazz, null, null);
        });
    }

    @Override
    public <R extends GXBaseApiResDto> @Nullable R findOneByCondition(@Nullable Table<String, String, Object> condition, Class<R> targetClazz, @Nullable Object extraData) {
        assertTargetClassNotNull(targetClazz);
        return findOneByCondition(condition, CollUtil.newHashSet("*"), targetClazz, extraData);
    }

    @Override
    public <R extends GXBaseApiResDto> @Nullable R findById(Long id, @Nullable Set<String> columns, Class<R> targetClazz) {
        if (Objects.isNull(id)) {
            throw new NullPointerException("Id must not be null");
        }
        assertTargetClassNotNull(targetClazz);
        HashBasedTable<String, String, Object> conditionTable = HashBasedTable.create();
        conditionTable.put("id", GXBuilderConstant.EQ, id);
        return findOneByCondition(conditionTable, columns, targetClazz, Dict.create());
    }

    @Override
    public <R extends GXBaseApiResDto> @Nullable R findById(Long id, Class<R> targetClazz) {
        if (Objects.isNull(id)) {
            throw new NullPointerException("Id must not be null");
        }
        assertTargetClassNotNull(targetClazz);
        return findById(id, CollUtil.newHashSet("*"), targetClazz);
    }

    @Override
    public <E> @Nullable E findSingleFieldByCondition(@Nullable Table<String, String, Object> condition, String column, Class<E> targetClazz) {
        return executeWithDynamicBindingCleanup(() -> {
            assertTargetClassNotNull(targetClazz);
            if (Objects.isNull(column)) {
                throw new NullPointerException("Column must not be null");
            }
            if (CharSequenceUtil.isBlank(column)) {
                throw new IllegalArgumentException("Column must not be blank");
            }
            Object result = invokeServeServiceMethod("findSingleFieldByCondition", convertTableConditionWithDefaultTable(condition), column, targetClazz);
            if (Objects.isNull(result)) {
                return null;
            }
            return convertFieldValue(result, targetClazz);
        });
    }

    @Override
    @SuppressWarnings("unchecked")
    public <ID, Q extends GXBaseApiReqDto> @Nullable ID updateOrCreate(Q reqDto, @Nullable Table<String, String, Object> condition, CopyOptions copyOptions) {
        return executeWithDynamicBindingCleanup(() -> {
            if (Objects.isNull(reqDto)) {
                throw new NullPointerException("Request dto must not be null");
            }
            if (Objects.isNull(copyOptions)) {
                throw new NullPointerException("Copy options must not be null");
            }

            List<GXCondition<?>> conditionList = Objects.nonNull(condition)
                    ? convertTableConditionWithDefaultTable(condition)
                    : Collections.emptyList();

            return (ID) invokeServeServiceMethod("updateOrCreate", reqDto, conditionList, copyOptions);
        });
    }

    @Override
    public <ID, Q extends GXBaseApiReqDto> @Nullable ID updateOrCreate(Q reqDto, CopyOptions copyOptions) {
        if (Objects.isNull(reqDto)) {
            throw new NullPointerException("Request dto must not be null");
        }
        if (Objects.isNull(copyOptions)) {
            throw new NullPointerException("Copy options must not be null");
        }
        return updateOrCreate(reqDto, HashBasedTable.create(), copyOptions);
    }

    @Override
    public <ID, Q extends GXBaseApiReqDto> @Nullable ID updateOrCreate(Q reqDto) {
        if (Objects.isNull(reqDto)) {
            throw new NullPointerException("Request dto must not be null");
        }
        return updateOrCreate(reqDto, CopyOptions.create());
    }

    @Override
    public <R> @Nullable GXPaginationResDto<R> paginate(@Nullable GXQueryParamReqProtocol reqProtocol, Class<R> targetClazz, @Nullable CopyOptions copyOptions) {
        return executeWithDynamicBindingCleanup(() -> {
            assertTargetClassNotNull(targetClazz);
            if (Objects.isNull(reqProtocol)) {
                return null;
            }
            GXBaseQueryParamInnerDto queryParam = buildQueryParam(reqProtocol);
            if (CharSequenceUtil.isEmpty(queryParam.getTableName())) {
                queryParam.setTableName(getTableName());
            }
            Object result = invokeServeServiceMethod("paginate", queryParam);
            if (Objects.isNull(result)) {
                return null;
            }
            if (!(result instanceof GXPaginationResDto<?> pagination)) {
                LOG.warn("Service result is not a pagination: resultType={}", result.getClass().getName());
                return null;
            }
            List<R> records = GXCommonUtils.convertSourceListToTargetList(pagination.getRecords(), targetClazz, null, copyOptions);
            return new GXPaginationResDto<>(records, pagination.getTotal(), pagination.getPages(), pagination.getPageSize(), pagination.getCurrentPage());
        });
    }

    @Override
    public <R> @Nullable GXPaginationResDto<R> paginate(@Nullable GXQueryParamReqProtocol reqProtocol, Class<R> targetClazz) {
        return paginate(reqProtocol, targetClazz, null);
    }

    @Override
    public Integer deleteCondition(@Nullable Table<String, String, Object> condition) {
        return executeWithDynamicBindingCleanup(() -> convertToInteger(invokeServeServiceMethod("deleteCondition", convertTableConditionWithDefaultTable(condition))));
    }

    @Override
    public Integer deleteSoftCondition(@Nullable Table<String, String, Object> condition) {
        return executeWithDynamicBindingCleanup(() -> convertToInteger(invokeServeServiceMethod("deleteSoftCondition", convertTableConditionWithDefaultTable(condition))));
    }

    @Override
    public Integer updateFieldByCondition(List<GXUpdateField<?>> updateFields, @Nullable Table<String, String, Object> condition) {
        return executeWithDynamicBindingCleanup(() -> {
            List<GXCondition<?>> conditionList = convertTableConditionWithDefaultTable(condition);
            return convertToInteger(invokeServeServiceMethod("updateFieldByCondition", updateFields, conditionList));
        });
    }

    @Override
    public boolean checkRecordIsExists(@Nullable Table<String, String, Object> condition) {
        return executeWithDynamicBindingCleanup(() -> Boolean.TRUE.equals(invokeServeServiceMethod("checkRecordIsExists", convertTableConditionWithDefaultTable(condition))));
    }

    @Override
    public Long count(@Nullable Table<String, String, Object> condition) {
        return executeWithDynamicBindingCleanup(() -> {
            Object result = invokeServeServiceMethod("countByCondition", convertTableConditionWithDefaultTable(condition));
            return Objects.isNull(result) ? 0L : convertValue(result, Long.class);
        });
    }

    @Override
    public <T, Q extends GXBaseApiReqDto> @Nullable T sourceToTarget(@Nullable Q reqDto, Class<T> targetClass, @Nullable String methodName, @Nullable CopyOptions copyOptions, @Nullable Dict extraData) {
        return executeWithDynamicBindingCleanup(() -> GXCommonUtils.convertSourceToTarget(reqDto, targetClass, methodName, copyOptions, extraData));
    }

    @Override
    public <T, Q extends GXBaseApiReqDto> @Nullable T sourceToTarget(@Nullable Q reqDto, Class<T> targetClass, @Nullable String methodName, @Nullable CopyOptions copyOptions) {
        return sourceToTarget(reqDto, targetClass, methodName, copyOptions, Dict.create());
    }

    @Override
    public <T, Q extends GXBaseApiReqDto> @Nullable T sourceToTarget(@Nullable Q reqDto, Class<T> targetClass) {
        return sourceToTarget(reqDto, targetClass, null, null);
    }

    @Override
    public void staticBindServeServiceClass(Class<?> serveServiceClass) {
        if (Objects.isNull(serveServiceClass)) {
            throw new IllegalArgumentException("Service class must not be null");
        }
        STATIC_SERVE_SERVICE_CLASS_MAP.put(getClass().getName(), serveServiceClass);
    }

    @Override
    public GXBaseServeApi callBindTargetServeSericeClass(@Nullable Class<?> targetServeServiceClass) {
        if (Objects.nonNull(targetServeServiceClass)) {
            DYNAMIC_SERVE_SERVICE_CLASS_THREAD_LOCAL.set(targetServeServiceClass);
        }
        return this;
    }

    @Override
    public @Nullable Object callMethod(String methodName, @Nullable Object... params) {
        return executeWithDynamicBindingCleanup(() -> invokeServeServiceMethod(methodName, params));
    }

    @Override
    public @Nullable Class<?> getServeServiceClass() {
        Class<?> serveServiceClass = DYNAMIC_SERVE_SERVICE_CLASS_THREAD_LOCAL.get();
        if (Objects.nonNull(serveServiceClass)) {
            return serveServiceClass;
        }
        return STATIC_SERVE_SERVICE_CLASS_MAP.get(getClass().getName());
    }

    @Override
    public List<GXCondition<?>> convertTableConditionToConditionExp(@Nullable Table<String, String, Object> condition) {
        return executeWithDynamicBindingCleanup(() -> convertTableConditionWithDefaultTable(condition));
    }

    @Override
    public List<GXCondition<?>> convertTableConditionToConditionExp(String tableNameAlias, @Nullable Table<String, String, Object> condition) {
        if (Objects.isNull(tableNameAlias)) {
            throw new NullPointerException("Table alias must not be null");
        }
        return GXCommonUtils.convertTableConditionToConditionExp(tableNameAlias, condition);
    }

    /**
     * 按协议显式构造内部查询参数，保留 {@link GXBaseQueryParamInnerDto} 的构建器默认值
     * （如 {@code paginateCount=true}、非空 {@code paramMap}），避免对象拷贝绕过构造器丢失默认值。
     */
    private GXBaseQueryParamInnerDto buildQueryParam(GXQueryParamReqProtocol reqProtocol) {
        return GXBaseQueryParamInnerDto.builder()
                .page(reqProtocol.getPage())
                .pageSize(reqProtocol.getPageSize())
                .condition(new ArrayList<>(reqProtocol.getCondition()))
                .orderByField(new LinkedHashMap<>(reqProtocol.getOrderByField()))
                .columns(new LinkedHashSet<>(reqProtocol.getColumns()))
                .groupByField(new LinkedHashSet<>(reqProtocol.getGroupByField()))
                .extraData(reqProtocol.getExtraData())
                .build();
    }

    private @Nullable String getTableName() {
        Object tableName = invokeServeServiceMethod("getTableName");
        if (Objects.nonNull(tableName)) {
            return tableName instanceof String str ? str : String.valueOf(tableName);
        }
        return null;
    }

    private List<GXCondition<?>> convertTableConditionWithDefaultTable(@Nullable Table<String, String, Object> condition) {
        return GXCommonUtils.convertTableConditionToConditionExp(getTableName(), condition);
    }

    private <T extends @Nullable Object> T executeWithDynamicBindingCleanup(Supplier<T> supplier) {
        try {
            return supplier.get();
        } finally {
            DYNAMIC_SERVE_SERVICE_CLASS_THREAD_LOCAL.remove();
        }
    }

    /**
     * 反射分派到绑定服务类。
     *
     * <p>{@link GXCommonUtils#reflectCallObjectMethod(Class, String, Object...)} 对"服务类未绑定、Spring Bean 缺失、
     * 方法不存在"返回 {@code null}，对真实调用失败抛出框架异常；本方法不再捕获异常，避免把业务/数据库错误静默降级为
     * 空结果或 0 行。</p>
     */
    private @Nullable Object invokeServeServiceMethod(String methodName, @Nullable Object... params) {
        if (CharSequenceUtil.isBlank(methodName)) {
            throw new IllegalArgumentException("Method name must not be blank");
        }
        Class<?> serveServiceClass = getServeServiceClass();
        if (Objects.isNull(serveServiceClass)) {
            LOG.warn("No bound service class found: api={}", getClass().getName());
            return null;
        }
        return GXCommonUtils.reflectCallObjectMethod(serveServiceClass, methodName, params);
    }

    private void assertTargetClassNotNull(Class<?> targetClazz) {
        if (Objects.isNull(targetClazz)) {
            throw new NullPointerException("Target type must not be null");
        }
    }

    private Set<String> defaultColumns(@Nullable Set<String> columns) {
        return Objects.isNull(columns) || columns.isEmpty() ? CollUtil.newHashSet("*") : columns;
    }

    private <R> List<R> convertCollectionResult(@Nullable Object result, Class<R> targetClazz, @Nullable CopyOptions copyOptions) {
        if (Objects.isNull(result)) {
            return Collections.emptyList();
        }
        if (!(result instanceof Collection<?> collection)) {
            LOG.warn("Service result is not a collection: resultType={}", result.getClass().getName());
            return Collections.emptyList();
        }
        return GXCommonUtils.convertSourceListToTargetList(collection, targetClazz, null, copyOptions);
    }

    /**
     * 转换服务返回的单值/元素：已是目标类型时直接复用，否则走框架统一转换（失败抛 {@link GXConvertException}）。
     */
    private <E> E convertFieldValue(Object value, Class<E> targetClazz) {
        if (targetClazz.isInstance(value)) {
            return targetClazz.cast(value);
        }
        return convertValue(value, targetClazz);
    }

    private <E> E convertValue(Object value, Class<E> targetClazz) {
        E converted = GXCommonUtils.convertSourceToTarget(value, targetClazz, null, null);
        if (Objects.isNull(converted)) {
            throw new GXConvertException("Conversion returned null: targetType=" + targetClazz.getName());
        }
        return converted;
    }

    private Integer convertToInteger(@Nullable Object value) {
        if (Objects.isNull(value)) {
            return 0;
        }
        return convertValue(value, Integer.class);
    }
}

package cn.maple.core.framework.api;

import cn.hutool.core.bean.copier.CopyOptions;
import cn.hutool.core.lang.Dict;
import cn.maple.core.framework.api.dto.req.GXBaseApiReqDto;
import cn.maple.core.framework.api.dto.res.GXBaseApiResDto;
import cn.maple.core.framework.dto.inner.condition.GXCondition;
import cn.maple.core.framework.dto.inner.field.GXUpdateField;
import cn.maple.core.framework.dto.protocol.req.GXQueryParamReqProtocol;
import cn.maple.core.framework.dto.res.GXPaginationResDto;
import com.google.common.collect.Table;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 通用数据 API 接口。
 *
 * <p>实现类通过反射把操作委托给绑定服务类（{@code getTableName}/{@code findByCondition}/...）。
 * 约定：</p>
 * <ul>
 *     <li>服务类未绑定、Spring 容器中不存在对应 Bean 或方法不存在时，查询类方法退化为空列表/{@code null}，
 *     写操作退化为 {@code null}/0，不抛异常；</li>
 *     <li>服务方法真实执行失败（业务异常、参数校验异常、反射访问失败、转换失败）时向上抛出
 *     {@code GXBusinessException}（含子类）或 {@code GXBeanValidateException}，不再静默吞掉；</li>
 *     <li>除 {@link #callBindTargetServeSericeClass(Class)} 设置的一次性动态绑定外，所有方法线程安全。</li>
 * </ul>
 */
public interface GXBaseServeApi {
    /**
     * 按条件查询并转换为目标类型列表。
     *
     * @param condition   条件表，可为 {@code null}（视为无附加条件）
     * @param targetClazz 结果元素类型，不可为 {@code null}
     * @return 转换后的结果列表，无结果时为空列表
     */
    <R extends GXBaseApiResDto> List<R> findByCondition(@Nullable Table<String, String, Object> condition, Class<R> targetClazz);

    /**
     * 按条件查询并按指定字段排序。
     *
     * @param condition   条件表，可为 {@code null}
     * @param orderField  排序字段及方向（升序/降序），可为 {@code null}
     * @param targetClazz 结果元素类型，不可为 {@code null}
     * @return 转换后的结果列表，无结果时为空列表
     */
    <R extends GXBaseApiResDto> List<R> findByCondition(@Nullable Table<String, String, Object> condition, @Nullable Map<String, String> orderField, Class<R> targetClazz);

    /**
     * 按条件查询并携带额外数据。
     *
     * @param condition   条件表，可为 {@code null}
     * @param targetClazz 结果元素类型，不可为 {@code null}
     * @param extraData   传递给服务的额外数据，可为 {@code null}
     * @return 转换后的结果列表，无结果时为空列表
     */
    <R extends GXBaseApiResDto> List<R> findByCondition(@Nullable Table<String, String, Object> condition, Class<R> targetClazz, @Nullable Object extraData);

    /**
     * 按条件查询指定列。
     *
     * @param condition   条件表，可为 {@code null}
     * @param columns     目标列集合，为空或 {@code null} 时查询全部列（{@code "*"}）
     * @param targetClazz 结果元素类型，不可为 {@code null}
     * @return 转换后的结果列表，无结果时为空列表
     */
    <E> List<E> findFieldByCondition(@Nullable Table<String, String, Object> condition, @Nullable Set<String> columns, Class<E> targetClazz);

    /**
     * 按条件查询单条记录。
     *
     * @param condition   条件表，可为 {@code null}
     * @param targetClazz 结果类型，不可为 {@code null}
     * @return 单条结果，不存在时返回 {@code null}
     */
    <R extends GXBaseApiResDto> @Nullable R findOneByCondition(@Nullable Table<String, String, Object> condition, Class<R> targetClazz);

    /**
     * 按条件查询单条记录并携带额外数据。
     *
     * @param condition   条件表，可为 {@code null}
     * @param targetClazz 结果类型，不可为 {@code null}
     * @param extraData   传递给服务的额外数据，可为 {@code null}
     * @return 单条结果，不存在时返回 {@code null}
     */
    <R extends GXBaseApiResDto> @Nullable R findOneByCondition(@Nullable Table<String, String, Object> condition, Class<R> targetClazz, @Nullable Object extraData);

    /**
     * 按条件查询单条记录的指定列并携带额外数据。
     *
     * @param condition   条件表，可为 {@code null}
     * @param columns     目标列集合，为空或 {@code null} 时查询全部列（{@code "*"}）
     * @param targetClazz 结果类型，不可为 {@code null}
     * @param extraData   传递给服务的额外数据，可为 {@code null}
     * @return 单条结果，不存在时返回 {@code null}
     */
    <R extends GXBaseApiResDto> @Nullable R findOneByCondition(@Nullable Table<String, String, Object> condition, @Nullable Set<String> columns, Class<R> targetClazz, @Nullable Object extraData);

    /**
     * 按主键查询单条记录（条件固定为 {@code id = id}）。
     *
     * @param id          主键值，不可为 {@code null}
     * @param columns     目标列集合，为空或 {@code null} 时查询全部列（{@code "*"}）
     * @param targetClazz 结果类型，不可为 {@code null}
     * @return 单条结果，不存在时返回 {@code null}
     */
    <R extends GXBaseApiResDto> @Nullable R findById(Long id, @Nullable Set<String> columns, Class<R> targetClazz);

    /**
     * 按主键查询全部列的单条记录。
     *
     * @param id          主键值，不可为 {@code null}
     * @param targetClazz 结果类型，不可为 {@code null}
     * @return 单条结果，不存在时返回 {@code null}
     */
    <R extends GXBaseApiResDto> @Nullable R findById(Long id, Class<R> targetClazz);

    /**
     * 按条件查询单个字段值。
     *
     * @param condition   条件表，可为 {@code null}
     * @param column      字段名，不可为空白
     * @param targetClazz 字段值类型，不可为 {@code null}
     * @return 字段值，不存在时返回 {@code null}
     */
    <E> @Nullable E findSingleFieldByCondition(@Nullable Table<String, String, Object> condition, String column, Class<E> targetClazz);

    /**
     * 按条件更新；记录不存在时创建。
     *
     * @param reqDto      请求 DTO，不可为 {@code null}
     * @param condition   更新条件表，可为 {@code null}（视为无条件列表）
     * @param copyOptions 拷贝选项，不可为 {@code null}
     * @return 服务返回的主键（类型由调用方泛型决定，不做运行时类型校验），可为 {@code null}
     */
    <ID, Q extends GXBaseApiReqDto> @Nullable ID updateOrCreate(Q reqDto, @Nullable Table<String, String, Object> condition, CopyOptions copyOptions);

    /**
     * 按请求 DTO 自身字段更新；不传条件表。
     *
     * @param reqDto      请求 DTO，不可为 {@code null}
     * @param copyOptions 拷贝选项，不可为 {@code null}
     * @return 服务返回的主键，可为 {@code null}
     */
    <ID, Q extends GXBaseApiReqDto> @Nullable ID updateOrCreate(Q reqDto, CopyOptions copyOptions);

    /**
     * 使用默认拷贝选项更新或创建。
     *
     * @param reqDto 请求 DTO，不可为 {@code null}
     * @return 服务返回的主键，可为 {@code null}
     */
    <ID, Q extends GXBaseApiReqDto> @Nullable ID updateOrCreate(Q reqDto);

    /**
     * 分页查询并转换记录类型。
     *
     * <p>返回值始终为新构造的分页对象，不修改服务返回的原对象；{@code copyOptions} 仅作用于结果记录转换，
     * 为 {@code null} 时沿用框架默认转换策略（源对象为 {@code GXBaseData} 子类时走 CGLIB 转换）。</p>
     *
     * @param reqProtocol 查询协议，可为 {@code null}（此时返回 {@code null}）
     * @param targetClazz 结果记录类型，不可为 {@code null}
     * @param copyOptions 记录转换拷贝选项，可为 {@code null}
     * @return 分页结果；协议为空或服务未返回合法分页对象时返回 {@code null}
     */
    <R> @Nullable GXPaginationResDto<R> paginate(@Nullable GXQueryParamReqProtocol reqProtocol, Class<R> targetClazz, @Nullable CopyOptions copyOptions);

    /**
     * 分页查询并转换记录类型，使用默认转换策略。
     *
     * @param reqProtocol 查询协议，可为 {@code null}
     * @param targetClazz 结果记录类型，不可为 {@code null}
     * @return 分页结果，可为 {@code null}
     */
    <R> @Nullable GXPaginationResDto<R> paginate(@Nullable GXQueryParamReqProtocol reqProtocol, Class<R> targetClazz);

    /**
     * 按条件物理删除。
     *
     * @param condition 条件表，可为 {@code null}（服务实现通常拒绝空条件）
     * @return 受影响行数，服务未返回结果时为 0
     */
    Integer deleteCondition(@Nullable Table<String, String, Object> condition);

    /**
     * 按条件逻辑删除。
     *
     * @param condition 条件表，可为 {@code null}（服务实现通常拒绝空条件）
     * @return 受影响行数，服务未返回结果时为 0
     */
    Integer deleteSoftCondition(@Nullable Table<String, String, Object> condition);

    /**
     * 按条件更新指定字段。
     *
     * @param updateFields 更新字段列表，不可为 {@code null}
     * @param condition    条件表，可为 {@code null}（服务实现通常拒绝空条件）
     * @return 受影响行数，服务未返回结果时为 0
     */
    Integer updateFieldByCondition(List<GXUpdateField<?>> updateFields, @Nullable Table<String, String, Object> condition);

    /**
     * 判断记录是否存在。
     *
     * @param condition 条件表，可为 {@code null}
     * @return 仅当服务明确返回 {@code Boolean.TRUE} 时返回 {@code true}
     */
    boolean checkRecordIsExists(@Nullable Table<String, String, Object> condition);

    /**
     * 按条件统计记录数。
     *
     * @param condition 条件表，可为 {@code null}
     * @return 记录数，服务未返回结果时为 0
     */
    Long count(@Nullable Table<String, String, Object> condition);

    /**
     * 请求 DTO 转换为目标对象并携带额外数据。
     *
     * @param reqDto      源对象，可为 {@code null}（返回 {@code null}）
     * @param targetClass 目标类型，不可为 {@code null}
     * @param methodName  目标对象上的后置处理方法名，可为 {@code null}（使用默认方法）
     * @param copyOptions 拷贝选项，可为 {@code null}（源为 {@code GXBaseData} 时走 CGLIB 转换）
     * @param extraData   传给后置处理方法的额外数据，可为 {@code null}
     * @return 目标对象，源为空时返回 {@code null}
     */
    <T, Q extends GXBaseApiReqDto> @Nullable T sourceToTarget(@Nullable Q reqDto, Class<T> targetClass, @Nullable String methodName, @Nullable CopyOptions copyOptions, @Nullable Dict extraData);

    /**
     * 请求 DTO 转换为目标对象。
     *
     * @param reqDto      源对象，可为 {@code null}
     * @param targetClass 目标类型，不可为 {@code null}
     * @param methodName  后置处理方法名，可为 {@code null}
     * @param copyOptions 拷贝选项，可为 {@code null}
     * @return 目标对象，源为空时返回 {@code null}
     */
    <T, Q extends GXBaseApiReqDto> @Nullable T sourceToTarget(@Nullable Q reqDto, Class<T> targetClass, @Nullable String methodName, @Nullable CopyOptions copyOptions);

    /**
     * 请求 DTO 转换为目标对象，使用默认拷贝策略（等价于 {@code copyOptions} 为 {@code null}：
     * 源为 {@code GXBaseData} 子类时走 CGLIB 转换，否则走 Hutool 拷贝）。
     *
     * @param reqDto      源对象，可为 {@code null}
     * @param targetClass 目标类型，不可为 {@code null}
     * @return 目标对象，源为空时返回 {@code null}
     */
    <T, Q extends GXBaseApiReqDto> @Nullable T sourceToTarget(@Nullable Q reqDto, Class<T> targetClass);

    /**
     * 为当前 API 实例静态绑定目标服务类（以当前实例的二进制类名 {@link Class#getName()} 作为键，后绑定覆盖前绑定）。
     *
     * @param serveServiceClass 服务类，不可为 {@code null}
     */
    void staticBindServeServiceClass(Class<?> serveServiceClass);

    /**
     * 为当前线程设置一次性动态绑定，仅对随后一次 API 操作生效，操作结束后自动清理。
     *
     * @param targetServeServiceClass 目标服务类，为 {@code null} 时不修改当前绑定
     * @return 当前 API 实例，便于链式调用
     */
    GXBaseServeApi callBindTargetServeSericeClass(@Nullable Class<?> targetServeServiceClass);

    /**
     * 反射调用绑定服务类的任意公开方法。
     *
     * @param methodName 方法名，不可为空白
     * @param params     方法实参，元素可为 {@code null}
     * @return 方法返回值；方法不存在或服务未绑定时返回 {@code null}
     */
    @Nullable Object callMethod(String methodName, @Nullable Object... params);

    /**
     * 获取当前生效的服务类（动态绑定优先于静态绑定）。
     *
     * @return 当前服务类，未绑定时返回 {@code null}
     */
    @Nullable Class<?> getServeServiceClass();

    /**
     * 把条件表转换为条件表达式列表，表别名取自绑定服务的 {@code getTableName()}。
     *
     * @param condition 条件表，可为 {@code null}（返回空列表）
     * @return 条件表达式列表
     */
    List<GXCondition<?>> convertTableConditionToConditionExp(@Nullable Table<String, String, Object> condition);

    /**
     * 把条件表按指定表别名转换为条件表达式列表。
     *
     * @param tableNameAlias 表别名，不可为 {@code null}
     * @param condition      条件表，可为 {@code null}（返回空列表）
     * @return 条件表达式列表
     */
    List<GXCondition<?>> convertTableConditionToConditionExp(String tableNameAlias, @Nullable Table<String, String, Object> condition);
}

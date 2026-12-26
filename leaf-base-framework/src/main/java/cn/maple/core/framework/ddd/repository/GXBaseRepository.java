package cn.maple.core.framework.ddd.repository;

import cn.hutool.core.lang.Assert;
import cn.hutool.core.lang.Dict;
import cn.maple.core.framework.dto.inner.GXBaseQueryParamInnerDto;
import cn.maple.core.framework.dto.inner.GXUnionTypeEnums;
import cn.maple.core.framework.dto.inner.GXValidateExistsDto;
import cn.maple.core.framework.dto.inner.condition.GXCondition;
import cn.maple.core.framework.dto.inner.field.GXUpdateField;
import cn.maple.core.framework.dto.res.GXPaginationResDto;
import cn.maple.core.framework.exception.GXBusinessException;
import jakarta.validation.ConstraintValidatorContext;

import java.io.Serializable;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * DDD 仓储基础契约，基于表/集合名与 {@link GXCondition} 提供通用持久化操作。
 *
 * <p>当前由 {@code GXMyBatisRepository}、{@code GXMongoRepository}、{@code GXElasticsearchRepository}
 * 实现。默认方法绑定 {@link #getTableName()} 对应的表/集合；带 {@code tableName} 参数的重载直接使用入参。
 * 本包为 {@code @NullUnmarked}，参数可空性与未命中返回值由实现决定，调用方须遵守以下边界：</p>
 * <ul>
 *     <li>除两个带 {@code page}/{@code pageSize} 的 {@code paginate} 默认重载外，默认方法对
 *     {@code condition}/{@code id}/{@code entity}/{@code updateFieldList} 等入参做非空断言，违例抛
 *     {@link IllegalArgumentException}；{@code paginate(Integer, Integer, List, Set)} 与
 *     {@code paginate(Integer, Integer, List)} 不校验 {@code condition}（是否接受 {@code null} 由实现决定）。
 *     带 {@code tableName} 参数的重载不在接口层校验：MyBatis 实现要求
 *     {@code condition} 非空，MongoDB 将 {@code null}/空条件视为无附加条件（删除/更新/检查返回
 *     {@code 0}/{@code false}），Elasticsearch 各方法校验不一致（见下条）。调用方应始终传入非空 {@code condition}。</li>
 *     <li>批量删除/更新（{@code deleteSoftCondition}、{@code deleteCondition}、{@code updateFieldByCondition}）
 *     的空条件保护由实现决定：MyBatis 的删除方法与 {@code updateFieldByCondition} 空列表抛
 *     {@link GXBusinessException}（后者 {@code null} 条件抛 {@link IllegalArgumentException}）；MongoDB 返回
 *     {@code 0}/{@code false}；Elasticsearch 的 {@code deleteCondition} 抛 {@link GXBusinessException}、
 *     {@code updateFieldByCondition} 对 {@code null} 条件抛 {@link IllegalArgumentException} 且空列表返回
 *     {@code 0}、{@code deleteSoftCondition} 无更新字段且无 {@code extraData} 时直接返回 {@code 0}。</li>
 *     <li>{@code findOneByCondition} 与 {@code findOneById} 未命中时的返回值不统一：MongoDB 返回空
 *     {@link Dict}，Elasticsearch 返回 {@code null}，MyBatis 透传 DAO 结果；调用方须兼容两种形态。</li>
 *     <li>{@code columns}、{@code extraData} 与 {@link #validateExists} 的校验上下文允许传 {@code null}。</li>
 *     <li>带 {@code unionQueryParamInnerDtoLst}、{@link GXUnionTypeEnums} 的重载为可选能力，默认抛
 *     {@link GXBusinessException}，当前仅 MyBatis 实现提供。</li>
 * </ul>
 *
 * <p>最小示例：</p>
 * <pre>{@code
 * class OrderRepository implements GXBaseRepository<OrderEntity, Long> {
 *     // 实现抽象方法，或继承 GXMyBatisRepository 复用实现
 * }
 * OrderRepository repository = ...;
 * List<Dict> rows = repository.findByCondition(List.of(new GXConditionEQ("t_order", "status", 1)));
 * Dict row = repository.findOneById(1L);
 * }</pre>
 *
 * @param <T>  实体/聚合类型
 * @param <ID> 主键类型，需可序列化
 */
public interface GXBaseRepository<T, ID extends Serializable> {
    ID updateOrCreate(T entity, List<GXCondition<?>> condition);

    default ID updateOrCreate(T entity) {
        Assert.notNull(entity, "Entity must not be null");
        return updateOrCreate(entity, Collections.emptyList());
    }

    List<Dict> findByCondition(GXBaseQueryParamInnerDto dbQueryParamInnerDto);

    /**
     * union 查询（可选能力），默认实现抛 {@link GXBusinessException}。
     *
     * @throws GXBusinessException 当前实现未提供 union 查询能力时抛出
     */
    default List<Dict> findByCondition(GXBaseQueryParamInnerDto masterQueryParamInnerDto, List<GXBaseQueryParamInnerDto> unionQueryParamInnerDtoLst, GXUnionTypeEnums unionTypeEnums) {
        throw new GXBusinessException("Please implement findByCondition");
    }

    List<Dict> findByCondition(String tableName, List<GXCondition<?>> condition);

    List<Dict> findByCondition(String tableName, List<GXCondition<?>> condition, Set<String> columns);

    default List<Dict> findByCondition(List<GXCondition<?>> condition) {
        Assert.notNull(condition, "Condition list must not be null");
        return findByCondition(getTableName(), condition);
    }

    default List<Dict> findByCondition(List<GXCondition<?>> condition, Set<String> columns) {
        Assert.notNull(condition, "Condition list must not be null");
        return findByCondition(getTableName(), condition, columns);
    }

    default List<Dict> findByCondition() {
        return findByCondition(getTableName(), Collections.emptyList());
    }

    default List<Dict> findByCondition(Set<String> columns) {
        return findByCondition(getTableName(), Collections.emptyList(), columns);
    }

    Dict findOneByCondition(GXBaseQueryParamInnerDto dbQueryParamInnerDto);

    /**
     * union 查询（可选能力），默认实现抛 {@link GXBusinessException}。
     *
     * @throws GXBusinessException 当前实现未提供 union 查询能力时抛出
     */
    default Dict findOneByCondition(GXBaseQueryParamInnerDto masterQueryParamInnerDto, List<GXBaseQueryParamInnerDto> unionQueryParamInnerDtoLst, GXUnionTypeEnums unionTypeEnums) {
        throw new GXBusinessException("Please implement findOneByCondition");
    }

    Dict findOneByCondition(String tableName, List<GXCondition<?>> condition);

    default Dict findOneByCondition(List<GXCondition<?>> condition) {
        Assert.notNull(condition, "Condition list must not be null");
        return findOneByCondition(getTableName(), condition);
    }

    Dict findOneByCondition(String tableName, List<GXCondition<?>> condition, Set<String> columns);

    default Dict findOneByCondition(List<GXCondition<?>> condition, Set<String> columns) {
        Assert.notNull(condition, "Condition list must not be null");
        return findOneByCondition(getTableName(), condition, columns);
    }

    Dict findOneById(String tableName, ID id, Set<String> columns);

    Dict findOneById(String tableName, ID id);

    default Dict findOneById(ID id) {
        Assert.notNull(id, "ID must not be null");
        return findOneById(getTableName(), id);
    }

    default Dict findOneById(ID id, Set<String> columns) {
        Assert.notNull(id, "ID must not be null");
        return findOneById(getTableName(), id, columns);
    }

    GXPaginationResDto<Dict> paginate(GXBaseQueryParamInnerDto dbQueryParamInnerDto);

    /**
     * union 分页查询（可选能力），默认实现抛 {@link GXBusinessException}。
     *
     * @throws GXBusinessException 当前实现未提供 union 查询能力时抛出
     */
    default GXPaginationResDto<Dict> paginate(GXBaseQueryParamInnerDto masterQueryParamInnerDto, List<GXBaseQueryParamInnerDto> unionQueryParamInnerDtoLst, GXUnionTypeEnums unionTypeEnums) {
        throw new GXBusinessException("Please implement paginate");
    }

    GXPaginationResDto<Dict> paginate(String tableName, Integer page, Integer pageSize, List<GXCondition<?>> condition, Set<String> columns);

    default GXPaginationResDto<Dict> paginate(Integer page, Integer pageSize, List<GXCondition<?>> condition, Set<String> columns) {
        return paginate(getTableName(), page, pageSize, condition, columns);
    }

    default GXPaginationResDto<Dict> paginate(Integer page, Integer pageSize, List<GXCondition<?>> condition) {
        return paginate(getTableName(), page, pageSize, condition, null);
    }

    Integer deleteSoftCondition(String tableName, List<GXCondition<?>> condition, Dict extraData);

    default Integer deleteSoftCondition(List<GXCondition<?>> condition, Dict extraData) {
        Assert.notNull(condition, "Condition list must not be null");
        return deleteSoftCondition(getTableName(), condition, extraData);
    }

    Integer deleteSoftCondition(String tableName, List<GXUpdateField<?>> updateFieldList, List<GXCondition<?>> condition, Dict extraData);

    default Integer deleteSoftCondition(List<GXUpdateField<?>> updateFieldList, List<GXCondition<?>> condition, Dict extraData) {
        Assert.notNull(updateFieldList, "Update field list must not be null");
        Assert.notNull(condition, "Condition list must not be null");
        return deleteSoftCondition(getTableName(), updateFieldList, condition, extraData);
    }

    Integer deleteCondition(String tableName, List<GXCondition<?>> condition);

    default Integer deleteCondition(List<GXCondition<?>> condition) {
        Assert.notNull(condition, "Condition list must not be null");
        return deleteCondition(getTableName(), condition);
    }

    boolean checkRecordIsExists(String tableName, List<GXCondition<?>> condition);

    default boolean checkRecordIsExists(List<GXCondition<?>> condition) {
        Assert.notNull(condition, "Condition list must not be null");
        return checkRecordIsExists(getTableName(), condition);
    }

    /**
     * 校验记录是否存在，供 Bean Validation 适配使用。
     *
     * @param validateExistsDto          校验参数（表名、字段、值及附加条件）
     * @param constraintValidatorContext 校验上下文；当前所有实现均忽略该参数，可传 {@code null}
     */
    boolean validateExists(GXValidateExistsDto validateExistsDto, ConstraintValidatorContext constraintValidatorContext);

    Integer updateFieldByCondition(String tableName, List<GXUpdateField<?>> updateFields, List<GXCondition<?>> condition);

    default Integer updateFieldByCondition(List<GXUpdateField<?>> updateFields, List<GXCondition<?>> condition) {
        Assert.notNull(updateFields, "Update field list must not be null");
        Assert.notNull(condition, "Condition list must not be null");
        return updateFieldByCondition(getTableName(), updateFields, condition);
    }

    default String getPrimaryKeyName(T entity) {
        Assert.notNull(entity, "Entity must not be null");
        return getPrimaryKeyName();
    }

    /**
     * 返回当前仓储对应的主键名；带实体参数的重载允许按实体类型解析。
     */
    String getPrimaryKeyName();

    default String getTableName(T entity) {
        Assert.notNull(entity, "Entity must not be null");
        return getTableName();
    }

    /**
     * 返回当前仓储对应的表/集合名；带实体参数的重载允许按实体类型解析。
     */
    String getTableName();
}

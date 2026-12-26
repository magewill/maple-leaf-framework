package cn.maple.core.framework.api.dto.req;

import cn.hutool.core.bean.copier.CopyOptions;
import cn.maple.core.framework.constant.GXCommonConstant;
import cn.maple.core.framework.dto.inner.GXJoinDto;
import cn.maple.core.framework.dto.inner.condition.GXCondition;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.jspecify.annotations.Nullable;

import java.io.Serializable;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * RPC 查询请求 DTO，字段语义与内部查询参数 {@code GXBaseQueryParamInnerDto} 对齐。
 *
 * <p>{@code page}/{@code pageSize} 默认沿用 {@link GXCommonConstant} 的默认分页参数；
 * 其余字段可为 {@code null}，由下游服务按默认规则处理。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class GXRpcQueryParamApiReqDto extends GXBaseApiReqDto implements Serializable {
    /**
     * 主表名，{@code null} 时由服务端取默认表名
     */
    private @Nullable String tableName;

    /**
     * 主表别名
     */
    private @Nullable String tableNameAlias;

    /**
     * 当前页码，默认第一页
     */
    private @Nullable Integer page = GXCommonConstant.DEFAULT_CURRENT_PAGE;

    /**
     * 每页条数，默认使用框架分页大小
     */
    private @Nullable Integer pageSize = GXCommonConstant.DEFAULT_PAGE_SIZE;

    /**
     * 查询条件列表
     */
    private @Nullable List<GXCondition<?>> condition;

    /**
     * 查询列集合，{@code null}/空时查询全部列
     */
    private @Nullable Set<String> columns;

    /**
     * 排序字段及方向
     */
    private @Nullable Map<String, String> orderByField;

    /**
     * 分组字段集合
     */
    private @Nullable Set<String> groupByField;

    /**
     * 查询结果后置处理方法名
     */
    private @Nullable String methodName;

    /**
     * HAVING 条件集合
     */
    private @Nullable Set<String> having;

    /**
     * 结果转换拷贝选项
     */
    private @Nullable CopyOptions copyOptions;

    /**
     * 限制返回条数
     */
    private @Nullable Integer limit;

    /**
     * JOIN 定义列表
     */
    private @Nullable List<GXJoinDto> joins;

    /**
     * 传给后置处理方法的额外数据
     */
    private @Nullable Object extraData;

    /**
     * 原始 SQL（非空时直接执行）
     */
    private @Nullable String rawSQL;

    /**
     * 是否忽略数据权限过滤，默认 {@code false}
     */
    private boolean ignoreDataFilter = false;
}

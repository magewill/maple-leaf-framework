package cn.maple.core.framework.api.dto.req;

import com.google.common.collect.HashBasedTable;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.jspecify.annotations.Nullable;

import java.io.Serializable;
import java.util.List;
import java.util.Set;

/**
 * HTTP 查询/更新请求 DTO。
 *
 * <p>字段全部可为 {@code null}，由调用方按操作类型选择使用：条件查询使用 {@code tableName/conditionLst/columns/column}，
 * 字段更新使用 {@code tableName/conditionLst/updateFieldLst}。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class GXHttpQueryParamApiReqDto extends GXBaseApiReqDto implements Serializable {
    private @Nullable String tableName;

    private @Nullable HashBasedTable<String, String, Object> conditionLst;

    /**
     * 更新字段
     * Quartet<String, String, String, Object>中每个字段的含义
     * 1. String: 表名
     * 2. String: 字段名
     * 3. String: GXUpdateField的子类的全名
     * 4. Object: 字段值
     */
    private @Nullable List<GXUpdateFieldRequest> updateFieldLst;

    private @Nullable Set<String> columns;

    private @Nullable String column;
}

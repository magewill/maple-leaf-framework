package cn.maple.core.framework.api.dto.req;

import org.jspecify.annotations.Nullable;

import java.io.Serializable;

/**
 * 字段更新请求项。
 *
 * @param tableName 表名/表别名
 * @param fieldName 字段名
 * @param className {@code GXUpdateField} 子类全限定名（由 {@code GXCommonUtils#convertUpdateFieldRequestLst} 解析并实例化）
 * @param value     字段值，可为 {@code null}（对应 SQL 置空语义）
 */
public record GXUpdateFieldRequest(String tableName, String fieldName, String className,
                                   @Nullable Object value) implements Serializable {
}

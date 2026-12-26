package cn.maple.core.framework.annotation;

import java.lang.annotation.*;

/**
 * 在类型上声明权限模块元数据，并作为其方法上 {@link GXPermission} 的默认模块信息。
 *
 * <p>{@link #moduleName()} 与 {@link #moduleCode()} 必须为非空白文本；空白值会导致该类型下
 * 权限项在采集阶段被跳过并记录 WARN。未声明本注解的类型，其方法上的 {@link GXPermission}
 * 不会被 {@code GXApplicationStartedListener} 采集。</p>
 */
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Target(ElementType.TYPE)
public @interface GXPermissionCtl {
    /**
     * 模块名称，不可为空白。
     */
    String moduleName();

    /**
     * 模块编码，不可为空白。
     */
    String moduleCode();
}

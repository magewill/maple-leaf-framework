package cn.maple.core.framework.annotation;

import java.lang.annotation.*;

/**
 * 在方法上声明权限项元数据。
 *
 * <p>仅当所属类型同时标注 {@link GXPermissionCtl} 时由 {@code GXApplicationStartedListener} 采集
 * （该监听器仅在 {@code dev}/{@code local}/{@code test} Profile 生效）。{@link #permissionName()}
 * 与 {@link #permissionCode()} 必须为非空白文本，空白项会被跳过并记录 WARN。模块编码与模块名称
 * 留空或为空白时回退到类型上的 {@link GXPermissionCtl} 对应值；回退后仍为空白时同样跳过。</p>
 */
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Target(ElementType.METHOD)
public @interface GXPermission {
    /**
     * 权限名称，不可为空白。
     */
    String permissionName();

    /**
     * 权限编码，不可为空白。
     */
    String permissionCode();

    /**
     * 模块编码；留空时使用类型上 {@link GXPermissionCtl#moduleCode()}。
     */
    String moduleCode() default "";

    /**
     * 模块名称；留空时使用类型上 {@link GXPermissionCtl#moduleName()}。
     */
    String moduleName() default "";
}

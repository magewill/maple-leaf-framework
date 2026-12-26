package cn.maple.core.framework.annotation;

import java.lang.annotation.*;

/**
 * 标记需要敏感字段加解密处理的数据类型。
 *
 * <p>配合 {@link GXSensitiveField} 使用：MyBatis 参数与结果集拦截器在写入/读取时对标注字段执行
 * 加解密，实际处理逻辑由容器中的 {@code GXSensitiveDataEncryptService} /
 * {@code GXSensitiveDataDecryptService} 实现。仅字符串字段会被处理；未标注本注解的类型不会
 * 触发批量加解密。本注解可被继承。</p>
 */
@Inherited
@Target({ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface GXSensitiveData {
}

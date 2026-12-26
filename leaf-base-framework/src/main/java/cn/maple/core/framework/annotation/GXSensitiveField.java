package cn.maple.core.framework.annotation;

import cn.maple.core.framework.service.GXSensitiveFieldDeEncryptService;

import java.lang.annotation.*;

/**
 * 标记需要加解密的字符串字段。
 *
 * <p>需配合类级 {@link GXSensitiveData} 使用，仅对 {@code String} 字段生效。默认使用容器中的
 * {@code GXSensitiveFieldDeEncryptService} Bean：加密调用 {@link #encryptAlgorithm()} 指定的方法，
 * 解密调用 {@link #decryAlgorithm()} 指定的方法，方法签名须为
 * {@code (String dataStr, String key, String... params)}。默认方法名与
 * {@link GXSensitiveFieldDeEncryptService} 的方法名一致。</p>
 */
@Target({ElementType.FIELD})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface GXSensitiveField {
    /**
     * 执行加解密的 Spring Bean 类型，默认 {@link GXSensitiveFieldDeEncryptService}。
     */
    Class<?> serviceClazz() default GXSensitiveFieldDeEncryptService.class;

    /**
     * 服务 Bean 上的加密方法名（不是算法名），默认 {@code encryptAlgorithm}。
     */
    String encryptAlgorithm() default "encryptAlgorithm";

    /**
     * 服务 Bean 上的解密方法名（不是算法名），默认 {@code decryptAlgorithm}。
     */
    String decryAlgorithm() default "decryptAlgorithm";

    /**
     * 加解密密钥；留空时使用配置项 {@code common.sensitive.data.key}，两者均缺失时抛出
     * {@code GXBusinessException}。
     */
    String deEncryptKey() default "";

    /**
     * 透传给加解密方法的扩展参数。
     */
    String[] params() default {};
}

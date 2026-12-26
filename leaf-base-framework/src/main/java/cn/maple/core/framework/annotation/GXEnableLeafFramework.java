package cn.maple.core.framework.annotation;

import org.springframework.boot.autoconfigure.AutoConfigurationExcludeFilter;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;

import java.lang.annotation.*;

/**
 * 在 Spring Boot 应用主类上声明启用 Maple Leaf Framework 组件扫描。
 *
 * <p>注解元数据等价于 {@code @ComponentScan("cn.maple")}，并排除 Spring Boot 自动配置类
 * （{@code AutoConfigurationExcludeFilter}）；扫描根固定为 {@code cn.maple}，不提供自定义包属性。
 * 框架自动配置类（{@code GXFrameworkConfig}、{@code GXCachingConfigurerAutoConfiguration}）通过
 * {@code META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports}
 * 自动装配注册，不由本注解导入；本注解也不设置加载优先级。</p>
 */
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.TYPE})
@Documented
@ComponentScan(
        value = {"cn.maple"},
        excludeFilters = {
                @ComponentScan.Filter(
                        type = FilterType.CUSTOM,
                        classes = AutoConfigurationExcludeFilter.class
                )
        }
)
//@Import({GXFrameworkConfig.class})
//@Order(Ordered.HIGHEST_PRECEDENCE)
public @interface GXEnableLeafFramework {
}

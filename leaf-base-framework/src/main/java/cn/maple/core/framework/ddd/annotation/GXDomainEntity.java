package cn.maple.core.framework.ddd.annotation;

import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

import java.lang.annotation.*;

/**
 * DDD 领域实体/聚合标记。
 *
 * <p>本注解元标注 {@link Component} 与 {@link Scope}（{@code prototype}）：位于组件扫描范围内
 * （例如主类使用 {@code @GXEnableLeafFramework} 扫描 {@code cn.maple}，或应用自定义
 * {@code @ComponentScan} 覆盖其包）的标注类会被注册为原型 Bean。原型作用域避免可变领域状态在并发调用间
 * 共享；注入到单例 Bean 时须通过 {@code ObjectProvider} 或每次从容器获取，直接 {@code new} 创建的实例
 * 不经过容器。</p>
 *
 * <p>简单示例：{@code @GXDomainEntity public class OrderEntity { ... }}</p>
 */
@Inherited
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.TYPE})
@Component
@Scope(value = ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public @interface GXDomainEntity {
}

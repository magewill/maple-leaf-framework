package cn.maple.core.framework.ddd.publisher;

import cn.maple.core.framework.exception.GXBusinessException;

/**
 * 领域事件发布器 SPI。
 *
 * <p>框架不提供默认 Bean 也不自动注册；下游需覆写 {@link #publish(Object)} 并声明为 Spring Bean
 * （可桥接 Spring {@code ApplicationEventPublisher} 或消息中间件）。未覆写时调用接口默认方法抛
 * {@link GXBusinessException}。本接口只有 default 方法、没有抽象方法，不能作为函数式接口或方法引用使用。</p>
 *
 * @see cn.maple.core.framework.util.GXEventPublisherUtils
 */
public interface GXDomainEventPublisher {
    /**
     * 发布领域事件。
     *
     * @param event 领域事件对象
     * @throws GXBusinessException 未覆写时接口默认方法抛出（消息 {@code Please implement publish}）
     */
    default void publish(Object event) {
        throw new GXBusinessException("Please implement publish");
    }
}

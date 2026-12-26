package cn.maple.core.framework.ddd.presenter;

/**
 * DDD 展现层（Presenter）标记契约，用于把领域对象或应用结果转换为对外协议/视图对象。
 *
 * <p>框架不提供实现也不自动注册 Bean；下游在适配层实现该接口（或其自定义子接口）并声明为
 * Spring Bean。</p>
 */
public interface GXBasePresenter {
}

package cn.maple.core.framework.ddd.factory;

/**
 * DDD 领域对象工厂标记契约，用于从持久化数据重建聚合/领域对象。
 *
 * <p>框架不提供实现也不自动注册 Bean；下游按领域需求实现并声明为 Spring Bean。</p>
 */
public interface GXBaseDomainObjectFactory {
}

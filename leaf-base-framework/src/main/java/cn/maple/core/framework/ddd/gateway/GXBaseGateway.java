package cn.maple.core.framework.ddd.gateway;

/**
 * DDD 网关（Gateway）标记契约，用于抽象对外部系统或远程服务的访问边界。
 *
 * <p>框架不提供实现也不自动注册 Bean；下游在基础设施层实现该接口（或其自定义子接口）并声明为
 * Spring Bean，领域层只依赖接口。</p>
 */
public interface GXBaseGateway {
}

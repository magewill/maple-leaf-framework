package cn.maple.core.framework.config.support;

import cn.maple.core.framework.config.cache.GXCaffeineCacheConfig;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.cache.annotation.CachingConfigurer;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.context.annotation.Bean;

/**
 * 注册框架默认的 {@link GXCachingConfigurerSupport}。
 *
 * <p>通过自动配置而非组件扫描注册，确保“容器中不存在其他
 * {@link CachingConfigurer}、存在框架缓存配置 {@link GXCaffeineCacheConfig} 且存在
 * {@code caffeineCacheManager} Bean”这一条件在用户配置（含 {@code @Bean} 方法声明的
 * {@link CachingConfigurer}）之后求值；下游可声明自己的 {@link CachingConfigurer}
 * 覆盖默认缓存错误处理器。</p>
 *
 * <p>同时要求 {@link GXCaffeineCacheConfig} Bean，避免未启用框架缓存配置（未扫描
 * {@code cn.maple}）但恰好定义了同名 {@code caffeineCacheManager} Bean 的应用被注册默认
 * 缓存配置器。</p>
 *
 * <p>本自动配置不声明 {@code @EnableCaching}，仅在容器已开启缓存注解时生效。</p>
 */
@AutoConfiguration
@ConditionalOnClass({CachingConfigurer.class, CaffeineCacheManager.class})
public class GXCachingConfigurerAutoConfiguration {
    @Bean
    @ConditionalOnMissingBean(CachingConfigurer.class)
    @ConditionalOnBean(value = GXCaffeineCacheConfig.class, name = "caffeineCacheManager")
    public GXCachingConfigurerSupport gxCachingConfigurerSupport(
            @Qualifier("caffeineCacheManager") CaffeineCacheManager caffeineCacheManager) {
        return new GXCachingConfigurerSupport(caffeineCacheManager);
    }
}

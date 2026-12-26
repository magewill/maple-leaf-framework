package cn.maple.core.framework.config;

import cn.maple.core.framework.config.support.GXCachingConfigurerAutoConfiguration;
import cn.maple.core.framework.config.cache.GXCaffeineCacheConfig;
import cn.maple.core.framework.config.support.GXCachingConfigurerSupport;
import cn.maple.core.framework.properties.GXCaffeineCacheManagerProperties;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.CachingConfigurer;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;


import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GXCachingConfigurerSupportContextTest {
    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(GXCachingConfigurerAutoConfiguration.class));

    @Test
    void isNotRegisteredWhenOnlyExternalCaffeineCacheManagerBeanExists() {
        contextRunner.withUserConfiguration(CaffeineManagerConfig.class).run(context -> {
            assertNull(context.getBeanProvider(GXCachingConfigurerSupport.class).getIfAvailable());
            assertTrue(context.getBeansOfType(CachingConfigurer.class).isEmpty());
        });
    }

    @Test
    void isRegisteredWhenFrameworkCacheConfigProvidesManager() {
        contextRunner.withUserConfiguration(GXCaffeineCacheConfig.class)
                .withBean(GXCaffeineCacheManagerProperties.class, GXCaffeineCacheManagerProperties::new)
                .run(context -> {
                    assertNotNull(context.getBeanProvider(GXCachingConfigurerSupport.class).getIfAvailable());
                    assertEquals(1, context.getBeansOfType(CachingConfigurer.class).size());
                });
    }

    @Test
    void isNotRegisteredWhenCaffeineCacheManagerBeanIsMissing() {
        contextRunner.run(context -> {
            assertNull(context.getBeanProvider(GXCachingConfigurerSupport.class).getIfAvailable());
            assertTrue(context.getBeansOfType(CachingConfigurer.class).isEmpty());
        });
    }

    @Test
    void backsOffWhenAnotherCachingConfigurerClassExists() {
        contextRunner.withUserConfiguration(GXCaffeineCacheConfig.class, UserConfigurerConfig.class)
                .withBean(GXCaffeineCacheManagerProperties.class, GXCaffeineCacheManagerProperties::new)
                .run(context -> {
                    assertNull(context.getBeanProvider(GXCachingConfigurerSupport.class).getIfAvailable());
                    assertEquals(1, context.getBeansOfType(CachingConfigurer.class).size());
                });
    }

    @Test
    void backsOffWhenAnotherCachingConfigurerIsDeclaredByBeanMethod() {
        contextRunner.withUserConfiguration(GXCaffeineCacheConfig.class, UserBeanMethodConfigurerConfig.class)
                .withBean(GXCaffeineCacheManagerProperties.class, GXCaffeineCacheManagerProperties::new)
                .run(context -> {
                    assertNull(context.getBeanProvider(GXCachingConfigurerSupport.class).getIfAvailable());
                    assertEquals(1, context.getBeansOfType(CachingConfigurer.class).size());
                });
    }

    @Test
    void registeredErrorHandlerSwallowsCacheFailureInCachingInterceptor() {
        contextRunner.withUserConfiguration(FailingCacheConfig.class, CachingEnabledConfig.class)
                .run(context -> {
                    assertNotNull(context.getBeanProvider(GXCachingConfigurerSupport.class).getIfAvailable());
                    CacheTarget target = context.getBean(CacheTarget.class);
                    assertEquals("value", target.load());
                });
    }

    @Configuration
    static class CaffeineManagerConfig {
        @Bean("caffeineCacheManager")
        CaffeineCacheManager caffeineCacheManager() {
            return new CaffeineCacheManager();
        }
    }

    @Configuration
    static class FailingCacheConfig extends GXCaffeineCacheConfig {
        FailingCacheConfig() {
            super(new GXCaffeineCacheManagerProperties());
        }

        @Override
        @Bean("caffeineCacheManager")
        public CaffeineCacheManager caffeineCacheManager() {
            Cache cache = mock(Cache.class);
            when(cache.getName()).thenReturn("failing");
            when(cache.get(any())).thenThrow(new IllegalStateException("cache down"));
            when(cache.get(any(), any(Class.class))).thenThrow(new IllegalStateException("cache down"));
            return new CaffeineCacheManager() {
                @Override
                public Cache getCache(String name) {
                    return cache;
                }
            };
        }
    }

    @Configuration
    static class UserConfigurerConfig implements CachingConfigurer {
        @Bean
        @Override
        public CacheManager cacheManager() {
            return new CaffeineCacheManager();
        }
    }

    @Configuration
    static class UserBeanMethodConfigurerConfig {
        @Bean
        CachingConfigurer userCachingConfigurer() {
            return new CachingConfigurer() {
            };
        }
    }

    @Configuration
    @EnableCaching
    static class CachingEnabledConfig {
        @Bean
        CacheTarget cacheTarget() {
            return new CacheTarget();
        }
    }

    static class CacheTarget {
        @Cacheable(cacheNames = "failing", key = "'k'")
        public String load() {
            return "value";
        }
    }
}

package cn.maple.redisson.audit;

import cn.maple.core.framework.config.aware.GXApplicationContextAware;
import cn.maple.redisson.config.GXRedissonMQConfig;
import cn.maple.redisson.config.GXRedissonSpringDataConfig;
import cn.maple.redisson.properties.nacos.GXNacosRedissonCacheManagerProperties;
import cn.maple.redisson.properties.nacos.GXNacosRedissonMQProperties;
import cn.maple.redisson.properties.nacos.GXNacosRedissonProperties;
import cn.maple.redisson.services.impl.GXRedissonCacheServiceImpl;
import com.alibaba.nacos.api.NacosFactory;
import com.alibaba.nacos.api.PropertyKeyConst;
import com.alibaba.nacos.api.config.ConfigService;
import com.alibaba.nacos.api.config.ConfigType;
import com.alibaba.nacos.api.exception.NacosException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.redisson.spring.cache.CacheConfig;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.context.ConfigurationPropertiesAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies the Nacos configuration mode against a real Nacos server and a real Redis server.
 * <p>
 * Required dataIds ({@code redisson.yml}, {@code redisson-cache-config.yml},
 * {@code redisson-mq.yml}) are published from environment variables before the context starts, and
 * removed afterwards when this test created them. Existing dataIds are never overwritten.
 *
 * <pre>
 * $env:AUDIT_REDIS_HOST="&lt;redis-host&gt;"
 * $env:AUDIT_REDIS_PASSWORD="&lt;from-environment&gt;"
 * $env:AUDIT_NACOS_SERVER_ADDR="127.0.0.1:8848"
 * $env:AUDIT_NACOS_USERNAME="nacos"
 * $env:AUDIT_NACOS_PASSWORD="&lt;from-environment&gt;"
 * $env:AUDIT_NACOS_NAMESPACE="&lt;namespace-id&gt;"
 * mvn -pl leaf-base-redisson -o clean test -Dtest=GXRedissonNacosModeRealServiceTest
 * </pre>
 */
@EnabledIfEnvironmentVariable(named = "AUDIT_REDIS_HOST", matches = ".+")
@EnabledIfEnvironmentVariable(named = "AUDIT_REDIS_PASSWORD", matches = ".+")
@EnabledIfEnvironmentVariable(named = "AUDIT_NACOS_SERVER_ADDR", matches = ".+")
@EnabledIfEnvironmentVariable(named = "AUDIT_NACOS_PASSWORD", matches = ".+")
@EnabledIfEnvironmentVariable(named = "AUDIT_NACOS_NAMESPACE", matches = ".+")
@DisplayName("Nacos configuration mode against a real Nacos and Redis")
class GXRedissonNacosModeRealServiceTest {

    private static final String GROUP = "DEFAULT_GROUP";
    private static final List<String> CREATED_DATA_IDS = new ArrayList<>();
    private static ConfigService configService;
    private static String runId;
    private static String cacheName;

    @BeforeAll
    static void publishNacosConfiguration() throws NacosException {
        runId = GXRedissonRealServiceSupport.newRunId();
        cacheName = GXRedissonRealServiceSupport.cacheName(runId);

        Properties properties = new Properties();
        properties.put(PropertyKeyConst.SERVER_ADDR, GXRedissonRealServiceSupport.requireEnv("AUDIT_NACOS_SERVER_ADDR"));
        properties.put(PropertyKeyConst.USERNAME, nacosUsername());
        properties.put(PropertyKeyConst.PASSWORD, GXRedissonRealServiceSupport.requireEnv("AUDIT_NACOS_PASSWORD"));
        properties.put(PropertyKeyConst.NAMESPACE, GXRedissonRealServiceSupport.requireEnv("AUDIT_NACOS_NAMESPACE"));
        configService = NacosFactory.createConfigService(properties);

        publishIfAbsent("redisson.yml", GXRedissonRealServiceSupport.connectionYaml());
        publishIfAbsent("redisson-cache-config.yml", GXRedissonRealServiceSupport.cacheYaml(cacheName));
        publishIfAbsent("redisson-mq.yml", GXRedissonRealServiceSupport.mqYaml());
    }

    @AfterAll
    static void removeNacosConfiguration() throws NacosException {
        GXRedissonRealServiceSupport.clearStaticCaches();
        if (configService == null) {
            return;
        }
        List<String> residual = new ArrayList<>();
        try {
            for (String dataId : CREATED_DATA_IDS) {
                try {
                    // removeConfig returns false on refusal without throwing; ignoring it would
                    // leave a config containing the Redis password behind, silently.
                    if (!configService.removeConfig(dataId, GROUP)) {
                        residual.add(dataId + " (removeConfig returned false)");
                    }
                } catch (NacosException e) {
                    residual.add(dataId + " (" + e.getErrCode() + ": " + e.getErrMsg() + ")");
                }
            }
        } finally {
            configService.shutDown();
            configService = null;
        }
        if (!residual.isEmpty()) {
            throw new IllegalStateException(
                    "Residual Nacos configs may still contain Redis credentials, remove them manually: " + residual);
        }
    }

    @Test
    @DisplayName("imported Nacos YAML is bound and the whole chain works")
    void nacosYamlDrivesTheRedissonChain() throws Exception {
        GXRedissonRealServiceSupport.clearStaticCaches();

        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(NacosModeApplication.class)
                .web(WebApplicationType.NONE)
                .properties(
                        "spring.cloud.nacos.config.server-addr=" + GXRedissonRealServiceSupport.requireEnv("AUDIT_NACOS_SERVER_ADDR"),
                        "spring.cloud.nacos.config.username=" + nacosUsername(),
                        "spring.cloud.nacos.config.password=" + GXRedissonRealServiceSupport.requireEnv("AUDIT_NACOS_PASSWORD"),
                        "spring.cloud.nacos.config.namespace=" + GXRedissonRealServiceSupport.requireEnv("AUDIT_NACOS_NAMESPACE"),
                        "spring.cloud.nacos.config.group=" + GROUP,
                        "spring.cloud.nacos.config.import-check.enabled=false",
                        "spring.cloud.nacos.discovery.enabled=false",
                        "spring.config.import=optional:nacos:redisson.yml?group=" + GROUP + "&refreshEnabled=false,"
                                + "optional:nacos:redisson-cache-config.yml?group=" + GROUP + "&refreshEnabled=false,"
                                + "optional:nacos:redisson-mq.yml?group=" + GROUP + "&refreshEnabled=false",
                        "maple.framework.mq.redisson.enable=true",
                        "spring.main.banner-mode=off")
                .run()) {

            GXNacosRedissonProperties properties = context.getBean(GXNacosRedissonProperties.class);
            assertTrue(properties.getConfig().containsKey(GXRedissonRealServiceSupport.CONFIG_MAP_KEY),
                    "redisson.yml from Nacos was not bound");
            assertEquals(GXRedissonRealServiceSupport.expectedRedisAddress(),
                    properties.getConfig().get(GXRedissonRealServiceSupport.CONFIG_MAP_KEY).getAddress());

            GXNacosRedissonCacheManagerProperties cacheProperties =
                    context.getBean(GXNacosRedissonCacheManagerProperties.class);
            CacheConfig auditCache = cacheProperties.getConfig().get(cacheName);
            assertNotNull(auditCache, "redisson-cache-config.yml from Nacos was not bound");
            assertEquals(600_000L, auditCache.getTTL());
            assertEquals(30_000L, auditCache.getMaxIdleTime());

            GXNacosRedissonMQProperties mqProperties = context.getBean(GXNacosRedissonMQProperties.class);
            assertTrue(mqProperties.getConfig().containsKey(GXRedissonRealServiceSupport.CONFIG_MAP_KEY),
                    "redisson-mq.yml from Nacos was not bound");
            assertEquals(GXRedissonRealServiceSupport.expectedRedisAddress(),
                    mqProperties.getConfig().get(GXRedissonRealServiceSupport.CONFIG_MAP_KEY).getAddress());

            GXRedissonRealServiceSupport.verifyBehaviors(context, runId);
        }
    }

    private static void publishIfAbsent(String dataId, String content) throws NacosException {
        String existing = configService.getConfig(dataId, GROUP, 5_000L);
        if (existing != null && !existing.isBlank()) {
            Assumptions.abort("Nacos namespace already contains dataId [" + dataId
                    + "]; refusing to overwrite an existing configuration");
        }
        boolean published = configService.publishConfig(dataId, GROUP, content, ConfigType.YAML.getType());
        assertTrue(published, "failed to publish " + dataId + " to Nacos");
        CREATED_DATA_IDS.add(dataId);
    }

    private static String nacosUsername() {
        return GXRedissonRealServiceSupport.optionalEnv("AUDIT_NACOS_USERNAME").isEmpty()
                ? "nacos"
                : GXRedissonRealServiceSupport.optionalEnv("AUDIT_NACOS_USERNAME");
    }

    @Configuration(proxyBeanMethods = false)
    @Import({
            GXNacosRedissonProperties.class,
            GXNacosRedissonCacheManagerProperties.class,
            GXNacosRedissonMQProperties.class,
            GXRedissonSpringDataConfig.class,
            GXRedissonMQConfig.class,
            GXRedissonCacheServiceImpl.class,
            GXApplicationContextAware.class,
            ConfigurationPropertiesAutoConfiguration.class
    })
    static class NacosModeApplication {
    }
}

package cn.maple.redisson.audit;

import cn.maple.core.framework.config.aware.GXApplicationContextAware;
import cn.maple.redisson.config.GXRedissonMQConfig;
import cn.maple.redisson.config.GXRedissonSpringDataConfig;
import cn.maple.redisson.properties.local.GXLocalRedissonCacheManagerProperties;
import cn.maple.redisson.properties.local.GXLocalRedissonMQProperties;
import cn.maple.redisson.properties.local.GXLocalRedissonProperties;
import cn.maple.redisson.properties.local.GXLocalRedissonStreamMQProperties;
import cn.maple.redisson.services.impl.GXRedissonCacheServiceImpl;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.redisson.spring.cache.CacheConfig;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.context.ConfigurationPropertiesAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies the local configuration mode against a real Redis server.
 * <p>
 * {@code GXLocal*Properties} are conditional on the absence of the Nacos annotation, so this test
 * only runs when {@code nacos-client} is really absent from the test classpath. Run it with the
 * {@code local-config-mode} profile, which marks {@code leaf-base-nacos} optional and removes
 * {@code nacos-client} from the surefire classpath. When the annotation is still present the test
 * is skipped instead of faking the condition with a filtered class loader.
 * <p>
 * The profile-specific YAML files are generated into {@code target/test-classes} from environment
 * variables, so no credential is written into a tracked file.
 *
 * <pre>
 * $env:AUDIT_REDIS_HOST="&lt;redis-host&gt;"
 * $env:AUDIT_REDIS_PASSWORD="&lt;from-environment&gt;"
 * mvn -pl leaf-base-redisson -o clean test -Plocal-config-mode -Dtest=GXRedissonLocalModeRealServiceTest
 * </pre>
 */
@EnabledIfEnvironmentVariable(named = "AUDIT_REDIS_HOST", matches = ".+")
@EnabledIfEnvironmentVariable(named = "AUDIT_REDIS_PASSWORD", matches = ".+")
@EnabledIf("localModeSelectable")
@DisplayName("Local configuration mode against a real Redis")
class GXRedissonLocalModeRealServiceTest {

    private static final String NACOS_ANNOTATION =
            "com.alibaba.nacos.api.config.annotation.NacosConfigurationProperties";

    private static Path localDirectory;
    private static String runId;
    private static String cacheName;

    /**
     * The local mode only exists when Nacos is absent, so the class is skipped (not silently
     * ignored) unless the {@code local-config-mode} profile removed {@code nacos-client}.
     */
    static boolean localModeSelectable() {
        return !nacosAnnotationPresent();
    }

    @BeforeAll
    static void writeLocalProfileConfiguration() throws IOException {
        runId = GXRedissonRealServiceSupport.newRunId();
        cacheName = GXRedissonRealServiceSupport.cacheName(runId);
        localDirectory = GXRedissonRealServiceSupport.testClassesRoot().resolve("local");
        Files.createDirectories(localDirectory);
        write("redisson.yml", GXRedissonRealServiceSupport.connectionYaml());
        write("redisson-cache-config.yml", GXRedissonRealServiceSupport.cacheYaml(cacheName));
        write("redisson-mq.yml", GXRedissonRealServiceSupport.mqYaml());
        write("redisson-stream-mq.yml", GXRedissonRealServiceSupport.streamMqYaml());
    }

    @AfterAll
    static void deleteLocalProfileConfiguration() throws IOException {
        GXRedissonRealServiceSupport.clearStaticCaches();
        if (localDirectory == null) {
            return;
        }
        Files.deleteIfExists(localDirectory.resolve("redisson.yml"));
        Files.deleteIfExists(localDirectory.resolve("redisson-cache-config.yml"));
        Files.deleteIfExists(localDirectory.resolve("redisson-mq.yml"));
        Files.deleteIfExists(localDirectory.resolve("redisson-stream-mq.yml"));
        Files.deleteIfExists(localDirectory);
    }

    @Test
    @DisplayName("profile-specific YAML is bound and the whole chain works")
    void localProfileYamlDrivesTheRedissonChain() {
        GXRedissonRealServiceSupport.clearStaticCaches();

        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(ConfigurationPropertiesAutoConfiguration.class))
                .withUserConfiguration(LocalModeApplication.class)
                .withPropertyValues(
                        "spring.profiles.active=local",
                        "maple.framework.mq.redisson.enable=true",
                        "spring.main.banner-mode=off")
                .run(context -> {
                    assertThat(context).hasNotFailed();

                    GXLocalRedissonProperties properties = context.getBean(GXLocalRedissonProperties.class);
                    assertTrue(properties.getConfig().containsKey(GXRedissonRealServiceSupport.CONFIG_MAP_KEY),
                            "local redisson.yml was not bound");
                    assertNotNull(properties.getConfig().get(GXRedissonRealServiceSupport.CONFIG_MAP_KEY).getAddress());

                    GXLocalRedissonCacheManagerProperties cacheProperties =
                            context.getBean(GXLocalRedissonCacheManagerProperties.class);
                    CacheConfig auditCache = cacheProperties.getConfig().get(cacheName);
                    assertNotNull(auditCache, "local redisson-cache-config.yml was not bound");
                    assertEquals(600_000L, auditCache.getTTL());
                    assertEquals(30_000L, auditCache.getMaxIdleTime());

                    GXLocalRedissonMQProperties mqProperties = context.getBean(GXLocalRedissonMQProperties.class);
                    assertTrue(mqProperties.getConfig().containsKey(GXRedissonRealServiceSupport.CONFIG_MAP_KEY),
                            "local redisson-mq.yml was not bound");
                    assertEquals(GXRedissonRealServiceSupport.expectedRedisAddress(),
                            mqProperties.getConfig().get(GXRedissonRealServiceSupport.CONFIG_MAP_KEY).getAddress());

                    // redisson-stream-mq.yml has no runtime consumer in this context; binding is the
                    // only observable evidence that its @PropertySource path and prefix are correct.
                    GXLocalRedissonStreamMQProperties streamProperties =
                            context.getBean(GXLocalRedissonStreamMQProperties.class);
                    assertEquals("mq:stream:", streamProperties.getStreamPrefix());
                    assertEquals("default-group", streamProperties.getConsumerGroup());
                    assertTrue(streamProperties.isAppendInstanceIdToConsumerName());

                    GXRedissonRealServiceSupport.verifyBehaviors(context, runId);
                });
    }

    private static boolean nacosAnnotationPresent() {
        try {
            Class.forName(NACOS_ANNOTATION, false, GXRedissonLocalModeRealServiceTest.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    private static void write(String fileName, String content) throws IOException {
        Files.writeString(localDirectory.resolve(fileName), content, StandardCharsets.UTF_8);
    }

    @Configuration(proxyBeanMethods = false)
    @Import({
            GXLocalRedissonProperties.class,
            GXLocalRedissonCacheManagerProperties.class,
            GXLocalRedissonMQProperties.class,
            GXLocalRedissonStreamMQProperties.class,
            GXRedissonSpringDataConfig.class,
            GXRedissonMQConfig.class,
            GXRedissonCacheServiceImpl.class,
            GXApplicationContextAware.class
    })
    static class LocalModeApplication {
    }
}

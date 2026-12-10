package cn.maple.sso.properties;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import cn.maple.sso.properties.local.GXLocalSSOConfigProperties;
import cn.maple.sso.properties.local.GXLocalUrlWhiteListsConfigProperties;
import cn.maple.sso.properties.nacos.GXNacosSSOConfigProperties;
import cn.maple.sso.properties.nacos.GXNacosUrlWhiteListsConfigProperties;
import cn.maple.sso.service.GXTokenConfigService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Import;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Configuration source and default value contract.
 */
class GXSSOConfigSourceTest {
    private static final List<String> REQUIRED_METADATA_KEYS = List.of(
            "sso.config.cache-fallback-enabled",
            "sso.config.capacity",
            "sso.config.nothing-annotation-pass",
            "sso.config.illegal-url");

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(TestApplication.class);

    @Test
    void sourceNacosIsDefault() {
        contextRunner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(GXNacosSSOConfigProperties.class);
            assertThat(context).doesNotHaveBean(GXLocalSSOConfigProperties.class);
            assertThat(context).hasSingleBean(GXNacosUrlWhiteListsConfigProperties.class);
            assertThat(context).doesNotHaveBean(GXLocalUrlWhiteListsConfigProperties.class);
        });
    }

    @Test
    void sourceLocalBindsLocalBeanOnlyWhenNacosClassesAreAbsent() {
        contextRunner
                .withClassLoader(new FilteredClassLoader(
                        "com.alibaba.nacos.api.config.annotation.NacosConfigurationProperties"))
                .withPropertyValues("spring.profiles.active=dev")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(GXLocalSSOConfigProperties.class);
                    assertThat(context).doesNotHaveBean(GXNacosSSOConfigProperties.class);
                    assertThat(context).hasSingleBean(GXLocalUrlWhiteListsConfigProperties.class);
                    assertThat(context).doesNotHaveBean(GXNacosUrlWhiteListsConfigProperties.class);
                });
    }

    @Test
    void defaultValuesMatchContract() {
        GXSSOProperties properties = new GXSSOProperties();

        assertEquals(GXSSOProperties.DEFAULT_CACHE_EXPIRES, properties.getCacheExpires());
        assertEquals(7200, properties.getCacheExpires());
        assertFalse(properties.isCacheFallbackEnabled());
        assertEquals(4096, properties.getCapacity());
        assertEquals("token", properties.getTokenName());
        assertEquals("uid", properties.getCookieName());
        assertEquals("/", properties.getCookiePath());
        assertTrue(properties.isCookieHttpOnly());
        assertFalse(properties.isCookieSecure());
        assertEquals("Lax", properties.getCookieSameSite());
        assertEquals(-1, properties.getCookieMaxAge());
        assertFalse(properties.isPermissionUri());
        assertFalse(properties.isTrustForwardedIpHeaders());
        assertTrue(properties.isNothingAnnotationPass(), "no-annotation handlers stay allowed by default");
        assertNull(properties.getIllegalUrl(), "no default illegal-url redirect target");
    }

    @Test
    void sensitiveFieldsHaveNoSourceDefaults() {
        GXSSOProperties properties = new GXSSOProperties();

        assertNull(properties.getSignKey(), "sign key must not carry a hard coded default");
        assertNull(properties.getRsaKeypass(), "RSA key password must not be hard coded");
        assertNull(properties.getRsaStorepass(), "RSA store password must not be hard coded");
    }

    @Test
    void defaultSecretIsDetected() {
        GXTokenConfigService tokenConfigService = new GXTokenConfigService() {
        };

        assertTrue(tokenConfigService.isDefaultTokenSecret(),
                "the framework default secret must be detectable for startup validation");
    }

    @Test
    void metadataContainsAllKeys() throws Exception {
        try (InputStream inputStream = getClass().getClassLoader()
                .getResourceAsStream("META-INF/additional-spring-configuration-metadata.json")) {
            assertNotNull(inputStream, "configuration metadata must be shipped with the module");
            String json = new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
            JSONObject metadata = JSONUtil.parseObj(json);
            List<String> names = metadata.getJSONArray("properties").stream()
                    .map(item -> ((JSONObject) item).getStr("name"))
                    .toList();

            assertTrue(names.containsAll(REQUIRED_METADATA_KEYS), "required keys must be registered: " + names);
            assertTrue(names.contains("sso.config.token-name"));
            assertTrue(names.contains("url.white-lists"));
        }
    }

    @SpringBootConfiguration
    @Import({
            GXLocalSSOConfigProperties.class,
            GXNacosSSOConfigProperties.class,
            GXLocalUrlWhiteListsConfigProperties.class,
            GXNacosUrlWhiteListsConfigProperties.class
    })
    static class TestApplication {
    }
}

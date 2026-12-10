package cn.maple.seata.integration;

import cn.maple.seata.properties.GXLocalSeataProperties;
import cn.maple.seata.properties.GXNacosSeataProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Nacos configuration source verification against a real Nacos server.
 *
 * <p>Requires {@code NACOS_PASSWORD} and {@code NACOS_NAMESPACE}; optional
 * {@code NACOS_SERVER_ADDR} (default {@code 127.0.0.1:8848}), {@code NACOS_USERNAME}
 * (default {@code nacos}) and {@code NACOS_GROUP} (default {@code DEFAULT_GROUP}).
 * The namespace must already contain {@code seata.yml} with {@code seata.it-marker=nacos-source}.</p>
 */
@EnabledIfEnvironmentVariable(named = "NACOS_PASSWORD", matches = ".+")
@EnabledIfEnvironmentVariable(named = "NACOS_NAMESPACE", matches = ".+")
@SpringBootTest(
        classes = GXSeataNacosConfigSourceSpringBootTest.TestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {
                "spring.cloud.nacos.config.import-check.enabled=false",
                "spring.cloud.nacos.config.server-addr=${NACOS_SERVER_ADDR:127.0.0.1:8848}",
                "spring.cloud.nacos.config.username=${NACOS_USERNAME:nacos}",
                "spring.cloud.nacos.config.password=${NACOS_PASSWORD}",
                "spring.cloud.nacos.config.namespace=${NACOS_NAMESPACE}",
                "spring.cloud.nacos.config.group=${NACOS_GROUP:DEFAULT_GROUP}",
                "spring.config.import=nacos:seata.yml?group=${NACOS_GROUP:DEFAULT_GROUP}&refreshEnabled=false",
                "spring.main.banner-mode=off"
        }
)
class GXSeataNacosConfigSourceSpringBootTest {
    @Autowired
    private Environment environment;

    @Autowired
    private ApplicationContext applicationContext;

    @Test
    void shouldLoadNacosConfigWhenRealNacosProvidesSeataYaml() {
        assertThat(environment.getProperty("seata.it-marker")).isEqualTo("nacos-source");
        assertThat(environment.getProperty("seata.application-id")).isEqualTo("maple-leaf-nacos-it");
        assertThat(environment.getProperty("seata.tx-service-group")).isEqualTo("maple_nacos_it_group");
        assertThat(applicationContext.getBeansOfType(GXNacosSeataProperties.class)).hasSize(1);
        assertThat(applicationContext.getBeansOfType(GXLocalSeataProperties.class)).isEmpty();
    }

    @SpringBootConfiguration
    @Import({GXLocalSeataProperties.class, GXNacosSeataProperties.class})
    static class TestApplication {
    }
}

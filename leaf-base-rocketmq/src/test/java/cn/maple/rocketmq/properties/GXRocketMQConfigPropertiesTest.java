package cn.maple.rocketmq.properties;

import cn.maple.rocketmq.properties.local.GXLocalRocketMQConfigProperties;
import cn.maple.rocketmq.properties.nacos.GXNacosRocketMQConfigProperties;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Import;

import static org.assertj.core.api.Assertions.assertThat;

class GXRocketMQConfigPropertiesTest {
    private static final String NACOS_ANNOTATION = "com.alibaba.nacos.api.config.annotation.NacosConfigurationProperties";

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(TestApplication.class)
            .withPropertyValues(
                    "spring.cloud.nacos.config.import-check.enabled=false",
                    "spring.profiles.active=default");

    @Test
    void loadsNacosConfigSourceWhenNacosAnnotationIsPresent() {
        contextRunner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(GXNacosRocketMQConfigProperties.class);
            assertThat(context).doesNotHaveBean(GXLocalRocketMQConfigProperties.class);
        });
    }

    @Test
    void loadsLocalConfigSourceWhenNacosAnnotationIsAbsent() {
        contextRunner
                .withClassLoader(new FilteredClassLoader(NACOS_ANNOTATION))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(GXLocalRocketMQConfigProperties.class);
                    assertThat(context).doesNotHaveBean(GXNacosRocketMQConfigProperties.class);
                    assertThat(context.getEnvironment().getProperty("rocketmq.test-marker")).isEqualTo("local-source");
                });
    }

    @Test
    void ignoresConfigSourceKeyBecauseSelectionIsClasspathBased() {
        contextRunner
                .withPropertyValues("rocketmq.config-source=local")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(GXNacosRocketMQConfigProperties.class);
                    assertThat(context).doesNotHaveBean(GXLocalRocketMQConfigProperties.class);
                });
    }

    @SpringBootConfiguration
    @Import({GXLocalRocketMQConfigProperties.class, GXNacosRocketMQConfigProperties.class})
    static class TestApplication {
    }
}

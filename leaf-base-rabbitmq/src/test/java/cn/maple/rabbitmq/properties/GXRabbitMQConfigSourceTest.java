package cn.maple.rabbitmq.properties;

import cn.maple.rabbitmq.properties.local.GXLocalRabbitMQProperties;
import cn.maple.rabbitmq.properties.nacos.GXNacosRabbitMQProperties;
import com.alibaba.nacos.api.config.annotation.NacosConfigurationProperties;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 配置来源由 classpath 是否存在 Nacos 注解类决定：存在用 Nacos 变体，缺失用本地变体。
 */
class GXRabbitMQConfigSourceTest {
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(GXLocalRabbitMQProperties.class, GXNacosRabbitMQProperties.class);

    @Test
    void shouldUseNacosWhenNacosClassPresent() {
        runner.run(context -> {
            assertThat(context).hasSingleBean(GXNacosRabbitMQProperties.class);
            assertThat(context).doesNotHaveBean(GXLocalRabbitMQProperties.class);
            assertThat(context.getBeansOfType(GXRabbitMQProperties.class)).hasSize(1);
        });
    }

    @Test
    void shouldUseLocalWhenNacosClassMissing() {
        runner.withClassLoader(new FilteredClassLoader(NacosConfigurationProperties.class))
                .withPropertyValues("spring.profiles.active=dev")
                .run(context -> {
                    assertThat(context).hasSingleBean(GXLocalRabbitMQProperties.class);
                    assertThat(context).doesNotHaveBean(GXNacosRabbitMQProperties.class);
                    assertThat(context.getBeansOfType(GXRabbitMQProperties.class)).hasSize(1);
                    assertThat(context.getEnvironment().getProperty("spring.rabbitmq.host"))
                            .isEqualTo("local-file-host");
                });
    }
}

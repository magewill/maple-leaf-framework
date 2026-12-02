package cn.maple.rocketmq.integration;

import cn.maple.rocketmq.dto.inner.GXRocketMQMessageReqDto;
import cn.maple.rocketmq.properties.local.GXLocalRocketMQConfigProperties;
import cn.maple.rocketmq.properties.nacos.GXNacosRocketMQConfigProperties;
import cn.maple.rocketmq.service.GXSendRocketMQService;
import cn.maple.rocketmq.service.impl.GXSendRocketMQServiceImpl;
import org.apache.rocketmq.spring.autoconfigure.RocketMQAutoConfiguration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Import;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 本地 YAML 配置源 + 真实 Broker 的集成验证。
 *
 * <p>本地变体只在类路径不存在 {@code NacosConfigurationProperties} 时装配，因此用
 * {@link FilteredClassLoader} 隐藏该注解类，让上下文真正走
 * {@code classpath:/it/rocket-mq.yml}（测试资源，由 {@code spring.profiles.active=it} 触发），
 * 再向真实 NameServer 发送一条同步消息。</p>
 *
 * <p>需要环境变量 {@code ROCKETMQ_NAME_SERVER}，缺失时整类跳过。</p>
 */
@Tag("integration")
@EnabledIfEnvironmentVariable(named = "ROCKETMQ_NAME_SERVER", matches = ".+")
class GXRocketMQLocalConfigSourceIT {
    private static final String TOPIC = "leaf-rocketmq-config-it-topic";

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withClassLoader(new FilteredClassLoader(
                    "com.alibaba.nacos.api.config.annotation.NacosConfigurationProperties"))
            .withUserConfiguration(TestApplication.class)
            .withPropertyValues(
                    "spring.cloud.nacos.config.import-check.enabled=false",
                    "spring.profiles.active=it",
                    "logging.level.org.apache.rocketmq=WARN");

    @Test
    void loadsLocalYamlAndSendsRealMessage() {
        contextRunner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(GXLocalRocketMQConfigProperties.class);
            assertThat(context).doesNotHaveBean(GXNacosRocketMQConfigProperties.class);
            assertThat(context.getEnvironment().getProperty("rocketmq.it-marker")).isEqualTo("local-source");
            assertThat(context.getEnvironment().getProperty("rocketmq.name-server"))
                    .isEqualTo(System.getenv("ROCKETMQ_NAME_SERVER"));

            GXSendRocketMQService service = context.getBean(GXSendRocketMQService.class);
            assertThat(service.syncSend(message())).isTrue();
        });
    }

    private GXRocketMQMessageReqDto message() {
        GXRocketMQMessageReqDto dto = new GXRocketMQMessageReqDto();
        dto.setTopic(TOPIC);
        dto.setTag("it");
        dto.setMessageKey("local-" + UUID.randomUUID());
        dto.setBody("{\"source\":\"local\",\"probe\":\"" + UUID.randomUUID() + "\"}");
        return dto;
    }

    @SpringBootConfiguration
    @ImportAutoConfiguration(RocketMQAutoConfiguration.class)
    @Import({GXLocalRocketMQConfigProperties.class, GXNacosRocketMQConfigProperties.class,
            GXSendRocketMQServiceImpl.class})
    static class TestApplication {
    }
}

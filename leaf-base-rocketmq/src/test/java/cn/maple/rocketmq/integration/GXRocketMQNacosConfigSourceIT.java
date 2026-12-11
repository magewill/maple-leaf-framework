package cn.maple.rocketmq.integration;

import cn.maple.rocketmq.dto.inner.GXRocketMQMessageReqDto;
import cn.maple.rocketmq.properties.local.GXLocalRocketMQConfigProperties;
import cn.maple.rocketmq.properties.nacos.GXNacosRocketMQConfigProperties;
import cn.maple.rocketmq.service.GXSendRocketMQService;
import cn.maple.rocketmq.service.impl.GXSendRocketMQServiceImpl;
import jakarta.annotation.Resource;
import org.apache.rocketmq.spring.autoconfigure.RocketMQAutoConfiguration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Nacos 配置源 + 真实 Broker 的集成验证。
 *
 * <p>通过 {@code spring.config.import=nacos:rocket-mq.yml} 从真实 Nacos 服务拉取配置，
 * 断言 {@code rocketmq.it-marker=nacos-source} 证明来源为 Nacos，再向真实 NameServer 发送一条
 * 同步消息。Nacos 侧的 dataId/group 由环境变量指定，凭据只从环境变量读取。</p>
 *
 * <p>需要环境变量 {@code ROCKETMQ_NAME_SERVER}、{@code NACOS_PASSWORD}、
 * {@code NACOS_NAMESPACE}；可选 {@code NACOS_SERVER_ADDR}（默认 {@code 127.0.0.1:8848}）、
 * {@code NACOS_USERNAME}（默认 {@code nacos}）、{@code NACOS_GROUP}（默认 {@code LEAF_IT}）。
 * 任一必填变量缺失时整类跳过。Nacos 侧的 {@code rocket-mq.yml} 中 ACL 凭据以
 * {@code ${ROCKETMQ_ACCESS_KEY:}} / {@code ${ROCKETMQ_SECRET_KEY:}} 占位符引用，凭据不落库。</p>
 */
@Tag("integration")
@EnabledIfEnvironmentVariable(named = "ROCKETMQ_NAME_SERVER", matches = ".+")
@EnabledIfEnvironmentVariable(named = "NACOS_PASSWORD", matches = ".+")
@EnabledIfEnvironmentVariable(named = "NACOS_NAMESPACE", matches = ".+")
@SpringBootTest(
        classes = GXRocketMQNacosConfigSourceIT.TestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {
                "spring.cloud.nacos.config.import-check.enabled=false",
                "spring.cloud.nacos.config.server-addr=${NACOS_SERVER_ADDR:127.0.0.1:8848}",
                "spring.cloud.nacos.config.username=${NACOS_USERNAME:nacos}",
                "spring.cloud.nacos.config.password=${NACOS_PASSWORD}",
                "spring.cloud.nacos.config.namespace=${NACOS_NAMESPACE}",
                "spring.cloud.nacos.config.group=${NACOS_GROUP:LEAF_IT}",
                "spring.config.import=nacos:rocket-mq.yml?group=${NACOS_GROUP:LEAF_IT}&refreshEnabled=false",
                "logging.level.org.apache.rocketmq=WARN"
        }
)
class GXRocketMQNacosConfigSourceIT {
    private static final String TOPIC = "leaf-rocketmq-config-it-topic";

    @Resource
    private Environment environment;

    @Resource
    private GXSendRocketMQService sendRocketMQService;

    @Test
    void loadsConfigFromNacosAndSendsRealMessage() {
        assertThat(environment.getProperty("rocketmq.it-marker")).isEqualTo("nacos-source");
        assertThat(environment.getProperty("rocketmq.name-server"))
                .isEqualTo(System.getenv("ROCKETMQ_NAME_SERVER"));
        assertThat(environment.getProperty("rocketmq.producer.group")).isEqualTo("leaf-rocketmq-it-nacos-group");
        assertThat(sendRocketMQService.syncSend(message())).isTrue();
    }

    private GXRocketMQMessageReqDto message() {
        GXRocketMQMessageReqDto dto = new GXRocketMQMessageReqDto();
        dto.setTopic(TOPIC);
        dto.setTag("it");
        dto.setMessageKey("nacos-" + UUID.randomUUID());
        dto.setBody("{\"source\":\"nacos\",\"probe\":\"" + UUID.randomUUID() + "\"}");
        return dto;
    }

    @SpringBootConfiguration
    @ImportAutoConfiguration(RocketMQAutoConfiguration.class)
    @Import({GXLocalRocketMQConfigProperties.class, GXNacosRocketMQConfigProperties.class,
            GXSendRocketMQServiceImpl.class})
    static class TestApplication {
    }
}

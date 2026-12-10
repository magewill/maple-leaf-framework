package cn.maple.core.datasource.it;

import cn.maple.core.datasource.config.GXDynamicDataSourceConfig;
import cn.maple.core.datasource.config.GXMyBatisPlusConfig;
import cn.maple.core.datasource.properties.nacos.GXNacosDynamicDataSourceProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.annotation.DirtiesContext;

/**
 * Verifies the structured condition classes against the real database using the Nacos datasource
 * configuration source.
 *
 * <p>Requires {@code -Dmaple.it.enabled=true}, {@code NACOS_PASSWORD} and {@code NACOS_NAMESPACE};
 * optional {@code NACOS_SERVER_ADDR} (default {@code 127.0.0.1:8848}), {@code NACOS_USERNAME}
 * (default {@code nacos}) and {@code NACOS_GROUP} (default {@code DEFAULT_GROUP}). The namespace
 * must already contain {@code datasource.yml} with the {@code dynamic.datasource.framework}
 * connection used by the test database.</p>
 */
@EnabledIfSystemProperty(named = "maple.it.enabled", matches = "true")
@EnabledIfEnvironmentVariable(named = "NACOS_PASSWORD", matches = ".+")
@EnabledIfEnvironmentVariable(named = "NACOS_NAMESPACE", matches = ".+")
@SpringBootTest(
        classes = GXNacosDataSourceConditionIT.TestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {
                "spring.cloud.nacos.config.import-check.enabled=false",
                "spring.cloud.nacos.config.server-addr=${NACOS_SERVER_ADDR:127.0.0.1:8848}",
                "spring.cloud.nacos.config.username=${NACOS_USERNAME:nacos}",
                "spring.cloud.nacos.config.password=${NACOS_PASSWORD}",
                "spring.cloud.nacos.config.namespace=${NACOS_NAMESPACE}",
                "spring.cloud.nacos.config.group=${NACOS_GROUP:DEFAULT_GROUP}",
                "spring.cloud.nacos.discovery.enabled=false",
                "spring.config.import=nacos:datasource.yml?group=${NACOS_GROUP:DEFAULT_GROUP}&refreshEnabled=false",
                "seata.enabled=false",
                "spring.autoconfigure.exclude=org.apache.seata.spring.boot.autoconfigure.SeataAutoConfiguration,org.apache.seata.spring.boot.autoconfigure.SeataDataSourceAutoConfiguration",
                "spring.main.banner-mode=off"
        }
)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class GXNacosDataSourceConditionIT extends GXDataSourceConditionSupport {
    @Test
    void structuredConditionsExecuteAgainstNacosDatasource() {
        verifyStructuredConditionsAgainstRealDatabase();
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @MapperScan(basePackages = "cn.maple.core.datasource.it.mapper")
    @Import({
            GXNacosDynamicDataSourceProperties.class,
            GXDynamicDataSourceConfig.class,
            GXMyBatisPlusConfig.class
    })
    static class TestApplication {
    }
}

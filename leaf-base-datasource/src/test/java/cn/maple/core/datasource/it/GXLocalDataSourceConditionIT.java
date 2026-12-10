package cn.maple.core.datasource.it;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

/**
 * Verifies the structured condition classes against the real database using the local datasource
 * configuration source ({@code dev/datasource.yml} and {@link TestDynamicDataSourceProperties}).
 *
 * <p>Enable with {@code -Dmaple.it.enabled=true -DIT_DB_URL=... -DIT_DB_USER=... -DIT_DB_PASSWORD=...}.</p>
 */
@SpringBootTest(classes = MyBatisListenerITApplication.class, properties = {
        "spring.cloud.nacos.config.import-check.enabled=false",
        "spring.cloud.nacos.config.enabled=false",
        "spring.cloud.nacos.discovery.enabled=false",
        "seata.enabled=false",
        "spring.autoconfigure.exclude=org.apache.seata.spring.boot.autoconfigure.SeataAutoConfiguration,org.apache.seata.spring.boot.autoconfigure.SeataDataSourceAutoConfiguration",
        "spring.main.banner-mode=off"
})
@EnabledIfSystemProperty(named = "maple.it.enabled", matches = "true")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class GXLocalDataSourceConditionIT extends GXDataSourceConditionSupport {
    @Test
    void structuredConditionsExecuteAgainstLocalDatasource() {
        verifyStructuredConditionsAgainstRealDatabase();
    }
}

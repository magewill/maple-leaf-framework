package cn.maple.redisson.audit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.FileSystemResource;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Guards {@code config/application-4.0-dev.yml}: the reference template must stay valid YAML and must
 * import every redisson dataId the module can read, otherwise downstream projects that copy it will
 * silently lose the cache config or fail to start when the MQ switch is enabled.
 */
@DisplayName("reference template imports all redisson dataIds")
class GXReferenceTemplateImportTest {

    private static final Path TEMPLATE = Path.of("..", "config", "application-4.0-dev.yml");

    @Test
    @DisplayName("template is valid YAML and imports the four redisson dataIds")
    void templateImportsRedissonDataIds() throws Exception {
        assertTrue(TEMPLATE.toFile().exists(), "template not found: " + TEMPLATE.toAbsolutePath());

        List<PropertySource<?>> sources = new YamlPropertySourceLoader()
                .load("application-4.0-dev", new FileSystemResource(TEMPLATE));
        assertNotNull(sources);
        assertTrue(!sources.isEmpty(), "template produced no property source");

        List<String> imports = new ArrayList<>();
        for (PropertySource<?> source : sources) {
            if (!(source.getSource() instanceof java.util.Map<?, ?> map)) {
                continue;
            }
            // YAML lists are flattened to keys such as spring.config.import[0].
            map.forEach((key, value) -> {
                if (String.valueOf(key).startsWith("spring.config.import")) {
                    imports.add(String.valueOf(value));
                }
            });
        }

        assertTrue(!imports.isEmpty(), "spring.config.import is missing from the template");
        for (String dataId : List.of("redisson.yml", "redisson-cache-config.yml",
                "redisson-mq.yml", "redisson-stream-mq.yml")) {
            // Match the whole entry, not a substring: 'foo-redisson.yml' or a file: location would
            // otherwise satisfy a contains() check without ever loading the Nacos dataId.
            String expected = "optional:nacos:" + dataId;
            assertEquals(1, imports.stream().filter(expected::equals).count(),
                    "template must import '" + expected + "' exactly once, actual imports=" + imports);
        }
    }
}
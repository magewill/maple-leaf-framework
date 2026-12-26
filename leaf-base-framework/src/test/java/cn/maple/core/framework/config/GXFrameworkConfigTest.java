package cn.maple.core.framework.config;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import jakarta.validation.constraints.NotNull;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.validation.autoconfigure.ValidationConfigurationCustomizer;
import org.springframework.context.MessageSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.StaticMessageSource;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class GXFrameworkConfigTest {
    private final ApplicationContextRunner jsonContextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(JacksonAutoConfiguration.class, GXFrameworkConfig.class));

    private final ApplicationContextRunner validationContextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(GXFrameworkConfig.class, ValidationAutoConfiguration.class));

    @Test
    void nullValuesAreSerializedAsEmptyValuesByDefault() {
        jsonContextRunner.run(context -> {
            JsonMapper mapper = context.getBean(JsonMapper.class);
            NullValueDto dto = new NullValueDto();
            dto.list = null;
            dto.map = null;

            String json = mapper.writeValueAsString(dto);

            assertTrue(json.contains("\"text\":\"\""), json);
            assertTrue(json.contains("\"list\":[]"), json);
            assertTrue(json.contains("\"map\":{}"), json);
            assertTrue(json.contains("\"number\":null"), json);
            assertTrue(json.contains("\"flag\":null"), json);
        });
    }

    @Test
    void nullNumberAndBooleanConversionHonorsConfigurationProperties() {
        jsonContextRunner
                .withPropertyValues(
                        "maple.framework.jackson.null_number_convertor_zero=true",
                        "maple.framework.jackson.null_number_convertor_false=true")
                .run(context -> {
                    JsonMapper mapper = context.getBean(JsonMapper.class);
                    String json = mapper.writeValueAsString(new NullValueDto());

                    assertTrue(json.contains("\"number\":0"), json);
                    assertTrue(json.contains("\"flag\":false"), json);
                });
    }

    @Test
    void unknownPropertiesAreIgnored() {
        jsonContextRunner.run(context -> {
            JsonMapper mapper = context.getBean(JsonMapper.class);

            NullValueDto dto = mapper.readValue("{\"text\":\"a\",\"unknown\":1}", NullValueDto.class);

            assertEquals("a", dto.text);
        });
    }

    @Test
    void guavaModuleIsRegisteredWhenGuavaModuleIsPresent() {
        jsonContextRunner.run(context -> assertTrue(context.containsBean("guavaJsonMapperBuilderCustomizer")));
    }

    @Test
    void baseJsonCustomizationStillAppliesWhenGuavaModuleIsAbsent() {
        jsonContextRunner
                .withClassLoader(new FilteredClassLoader("tools.jackson.datatype.guava"))
                .run(context -> {
                    assertFalse(context.containsBean("guavaJsonMapperBuilderCustomizer"));
                    assertTrue(context.containsBean("jsonMapperBuilderCustomizer"));
                    JsonMapper mapper = context.getBean(JsonMapper.class);

                    NullValueDto dto = mapper.readValue("{\"unknown\":1}", NullValueDto.class);
                    String json = mapper.writeValueAsString(dto);

                    assertNull(dto.text);
                    assertTrue(json.contains("\"text\":\"\""), json);
                });
    }

    @Test
    void validatorUsesFailFastByDefault() {
        validationContextRunner.run(context -> {
            Validator validator = context.getBean(Validator.class);

            assertEquals(1, context.getBeansOfType(Validator.class).size());
            Set<ConstraintViolation<IdentityDto>> violations = validator.validate(new IdentityDto());

            assertEquals(1, violations.size());
        });
    }

    @Test
    void validatorFailFastCanBeDisabled() {
        validationContextRunner
                .withPropertyValues("maple.framework.validator.fail-fast=false")
                .run(context -> {
                    Validator validator = context.getBean(Validator.class);

                    Set<ConstraintViolation<IdentityDto>> violations = validator.validate(new IdentityDto());

                    assertEquals(2, violations.size());
                });
    }

    @Test
    void customValidatorBeanBacksOffFrameworkValidator() {
        validationContextRunner
                .withUserConfiguration(CustomValidatorConfig.class)
                .run(context -> {
                    assertEquals(1, context.getBeansOfType(Validator.class).size());
                    assertFalse(context.containsBean("localValidatorFactoryBean"));
                    assertNotNull(context.getBean("customValidator", Validator.class));
                });
    }

    @Test
    void validationConfigurationCustomizersAreApplied() {
        AtomicBoolean customizerInvoked = new AtomicBoolean(false);
        validationContextRunner
                .withBean(ValidationConfigurationCustomizer.class,
                        () -> (ValidationConfigurationCustomizer) configuration -> customizerInvoked.set(true))
                .run(context -> {
                    context.getBean(Validator.class).validate(new IdentityDto());

                    assertTrue(customizerInvoked.get());
                });
    }

    @Test
    void validatorMessagesAreResolvedFromMessageSource() {
        validationContextRunner
                .withUserConfiguration(MessageSourceConfig.class)
                .run(context -> {
                    Locale previous = LocaleContextHolder.getLocale();
                    LocaleContextHolder.setLocale(Locale.US);
                    try {
                        Validator validator = context.getBean(Validator.class);
                        Set<ConstraintViolation<NameOnlyDto>> violations = validator.validate(new NameOnlyDto());

                        assertEquals(1, violations.size());
                        assertEquals("Name is required", violations.iterator().next().getMessage());
                    } finally {
                        LocaleContextHolder.setLocale(previous);
                    }
                });
    }

    static class NullValueDto {
        public String text = null;
        public List<String> list;
        public Map<String, String> map;
        public Integer number;
        public Boolean flag;
    }

    static class IdentityDto {
        @NotNull(message = "{user.name.required}")
        public String name;
        @NotNull
        public String code;
    }

    static class NameOnlyDto {
        @NotNull(message = "{user.name.required}")
        public String name;
    }

    @Configuration
    static class CustomValidatorConfig {
        @Bean("customValidator")
        Validator customValidator() {
            return mock(Validator.class);
        }
    }

    @Configuration
    static class MessageSourceConfig {
        @Bean
        MessageSource messageSource() {
            StaticMessageSource source = new StaticMessageSource();
            source.addMessage("user.name.required", Locale.US, "Name is required");
            source.addMessage("user.name.required", Locale.ROOT, "Name is required");
            return source;
        }
    }
}

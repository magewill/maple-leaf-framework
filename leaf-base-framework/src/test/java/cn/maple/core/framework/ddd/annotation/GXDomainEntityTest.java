package cn.maple.core.framework.ddd.annotation;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Scope;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.stereotype.Component;

import java.lang.annotation.Documented;
import java.lang.annotation.Inherited;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GXDomainEntityTest {
    @Test
    void shouldDeclareDocumentedInheritedComponentPrototypeMetadata() {
        assertTrue(GXDomainEntity.class.isAnnotationPresent(Documented.class));
        assertTrue(GXDomainEntity.class.isAnnotationPresent(Inherited.class));
        assertNotNull(AnnotatedElementUtils.findMergedAnnotation(GXDomainEntity.class, Component.class));
        Scope scope = AnnotatedElementUtils.findMergedAnnotation(GXDomainEntity.class, Scope.class);
        assertNotNull(scope);
        assertEquals(ConfigurableBeanFactory.SCOPE_PROTOTYPE, scope.value());
    }

    @Test
    void shouldRegisterAnnotatedEntityAsPrototypeBeanWhenScanned() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext(TestConfig.class)) {
            SampleEntity first = context.getBean(SampleEntity.class);
            SampleEntity second = context.getBean(SampleEntity.class);
            assertNotNull(first);
            assertNotNull(second);
            assertNotSame(first, second);
        }
    }

    @Configuration
    @ComponentScan(
            basePackageClasses = SampleEntity.class,
            useDefaultFilters = false,
            includeFilters = @ComponentScan.Filter(type = FilterType.ANNOTATION, classes = GXDomainEntity.class)
    )
    static class TestConfig {
    }

    @GXDomainEntity
    static class SampleEntity {
    }
}

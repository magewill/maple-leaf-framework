package cn.maple.core.framework.config;

import cn.maple.core.framework.util.GXCommonUtils;
import jakarta.validation.Validator;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.boot.validation.MessageInterpolatorFactory;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.boot.validation.autoconfigure.ValidationConfigurationCustomizer;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Role;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.BeanDescription;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.SerializationConfig;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.module.SimpleModule;
import tools.jackson.databind.ser.BeanPropertyWriter;
import tools.jackson.databind.ser.ValueSerializerModifier;
import tools.jackson.datatype.guava.GuavaModule;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 框架核心自动配置。
 *
 * <p>负责三项能力：</p>
 * <ul>
 *     <li>JSON 序列化定制：关闭未知属性失败与空 Bean 失败，对 {@code null} 的
 *     {@code CharSequence}/集合/数组/Map 输出空值，并可通过
 *     {@code maple.framework.jackson.null_number_convertor_zero} 与
 *     {@code maple.framework.jackson.null_number_convertor_false} 分别把 {@code null}
 *     的 Number/Boolean 输出为 {@code 0}/{@code false}；</li>
 *     <li>Guava 模块注册：仅在 {@code GuavaModule} 存在时注册，与基础 JSON 定制解耦；</li>
 *     <li>Bean Validation：容器中不存在 {@link Validator} Bean 时注册
 *     {@link LocalValidatorFactoryBean}，支持 {@code maple.framework.validator.fail-fast}
 *     （默认 {@code true}），并保留 Spring Boot 的 {@link ValidationConfigurationCustomizer}
 *     与基于 {@code MessageSource} 的消息插值能力。</li>
 * </ul>
 *
 * <p>通过 {@code AutoConfiguration.imports} 自动装配；{@code config} 包下其余配置类需由
 * 下游组件扫描覆盖 {@code cn.maple} 后生效。</p>
 */
@AutoConfiguration(
        after = JacksonAutoConfiguration.class,
        before = ValidationAutoConfiguration.class
)
public class GXFrameworkConfig {
    @Value("${maple.framework.validator.fail-fast:true}")
    private boolean failFast;

    @Value("${maple.framework.jackson.null_number_convertor_zero:false}")
    private boolean nullNumberConvertToZero;

    @Value("${maple.framework.jackson.null_number_convertor_false:false}")
    private boolean nullBooleanConvertToFalse;

    @Bean
    public JsonMapperBuilderCustomizer jsonMapperBuilderCustomizer() {
        return builder -> {
            builder.disable(SerializationFeature.FAIL_ON_EMPTY_BEANS);
            builder.disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);

            SimpleModule module = new SimpleModule();
            module.setSerializerModifier(new GXValueSerializerModifier(nullNumberConvertToZero, nullBooleanConvertToFalse));
            builder.addModule(module);
        };
    }

    @Bean
    @ConditionalOnClass(name = "tools.jackson.datatype.guava.GuavaModule")
    public JsonMapperBuilderCustomizer guavaJsonMapperBuilderCustomizer() {
        return builder -> builder.addModule(new GuavaModule());
    }

    @Bean
    @Role(BeanDefinition.ROLE_INFRASTRUCTURE)
    @ConditionalOnMissingBean(Validator.class)
    public LocalValidatorFactoryBean localValidatorFactoryBean(
            ApplicationContext applicationContext,
            ObjectProvider<ValidationConfigurationCustomizer> validationConfigurationCustomizers) {
        LocalValidatorFactoryBean bean = new LocalValidatorFactoryBean();
        bean.getValidationPropertyMap().put("hibernate.validator.fail_fast", String.valueOf(failFast));
        bean.setMessageInterpolator(new MessageInterpolatorFactory(applicationContext).getObject());
        bean.setConfigurationInitializer(configuration -> validationConfigurationCustomizers.orderedStream()
                .forEach(customizer -> customizer.customize(configuration)));
        return bean;
    }

    /**
     * 对 Bean 属性中的 {@code null} 值按属性类型输出默认空值的序列化修改器。
     */
    public static class GXValueSerializerModifier extends ValueSerializerModifier {
        private static final ValueSerializer<Object> NULL_STRING_SERIALIZER = new NullStringJsonSerializer();
        private static final ValueSerializer<Object> NULL_ARRAY_COLLECTION_SERIALIZER = new NullArrayOrCollectionJsonSerializer();
        private static final ValueSerializer<Object> NULL_MAP_SERIALIZER = new NullMapJsonSerializer();
        private static final ValueSerializer<Object> NULL_NUMBER_SERIALIZER = new NullNumberJsonSerializer();
        private static final ValueSerializer<Object> NULL_BOOLEAN_SERIALIZER = new NullBooleanJsonSerializer();

        private final boolean nullNumberConvertToZero;
        private final boolean nullBooleanConvertToFalse;

        /**
         * 兼容旧用法的无参构造器：从当前环境变量读取两项转换开关。
         */
        public GXValueSerializerModifier() {
            this(Boolean.TRUE.equals(GXCommonUtils.getEnvironmentValue(
                            "maple.framework.jackson.null_number_convertor_zero", Boolean.class, false)),
                    Boolean.TRUE.equals(GXCommonUtils.getEnvironmentValue(
                            "maple.framework.jackson.null_number_convertor_false", Boolean.class, false)));
        }

        public GXValueSerializerModifier(boolean nullNumberConvertToZero, boolean nullBooleanConvertToFalse) {
            this.nullNumberConvertToZero = nullNumberConvertToZero;
            this.nullBooleanConvertToFalse = nullBooleanConvertToFalse;
        }

        @Override
        public List<BeanPropertyWriter> changeProperties(
                SerializationConfig config,
                BeanDescription.Supplier beanDesc,
                List<BeanPropertyWriter> beanProperties) {
            for (BeanPropertyWriter writer : beanProperties) {
                Class<?> clazz = writer.getType().getRawClass();
                if (CharSequence.class.isAssignableFrom(clazz)) {
                    writer.assignNullSerializer(NULL_STRING_SERIALIZER);
                } else if (Collection.class.isAssignableFrom(clazz) || clazz.isArray()) {
                    writer.assignNullSerializer(NULL_ARRAY_COLLECTION_SERIALIZER);
                } else if (Map.class.isAssignableFrom(clazz)) {
                    writer.assignNullSerializer(NULL_MAP_SERIALIZER);
                } else if (Number.class.isAssignableFrom(clazz) && nullNumberConvertToZero) {
                    writer.assignNullSerializer(NULL_NUMBER_SERIALIZER);
                } else if (Boolean.class.isAssignableFrom(clazz) && nullBooleanConvertToFalse) {
                    writer.assignNullSerializer(NULL_BOOLEAN_SERIALIZER);
                }
            }
            return beanProperties;
        }
    }

    public static class NullStringJsonSerializer extends ValueSerializer<Object> {
        @Override
        public void serialize(@Nullable Object value, JsonGenerator gen, SerializationContext ctxt) throws JacksonException {
            gen.writeString("");
        }
    }

    public static class NullNumberJsonSerializer extends ValueSerializer<Object> {
        @Override
        public void serialize(@Nullable Object value, JsonGenerator gen, SerializationContext ctxt)
                throws JacksonException {
            gen.writeNumber(0);
        }
    }

    public static class NullBooleanJsonSerializer extends ValueSerializer<Object> {
        @Override
        public void serialize(@Nullable Object value, JsonGenerator gen, SerializationContext ctxt)
                throws JacksonException {
            gen.writeBoolean(false);
        }
    }

    public static class NullArrayOrCollectionJsonSerializer extends ValueSerializer<Object> {
        @Override
        public void serialize(@Nullable Object value, JsonGenerator gen, SerializationContext ctxt) throws JacksonException {
            gen.writeStartArray();
            gen.writeEndArray();
        }
    }

    public static class NullMapJsonSerializer extends ValueSerializer<Object> {
        @Override
        public void serialize(@Nullable Object value, JsonGenerator gen, SerializationContext ctxt) throws JacksonException {
            gen.writeStartObject();
            gen.writeEndObject();
        }
    }
}

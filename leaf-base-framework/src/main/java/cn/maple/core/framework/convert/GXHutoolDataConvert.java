package cn.maple.core.framework.convert;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.bean.copier.CopyOptions;
import cn.hutool.core.bean.copier.IJSONTypeConverter;
import cn.hutool.core.convert.Convert;
import cn.hutool.core.lang.Dict;
import cn.hutool.core.text.CharSequenceUtil;
import cn.hutool.core.util.ReflectUtil;
import cn.hutool.json.JSON;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import cn.maple.core.framework.dto.GXBaseData;
import cn.maple.core.framework.util.GXSpringContextUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.ObjectMapper;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Array;
import java.lang.reflect.Type;
import java.util.*;

/**
 * 基于 Hutool {@code Convert}/{@code BeanUtil} 的通用类型转换器。
 *
 * <p>转换约定：</p>
 * <ul>
 *   <li>作为 Hutool {@code Converter} 使用时通过 {@link #staticConvert(Type, Object)} 调用。</li>
 *   <li>空值转基本类型返回默认值；目标为 {@code Optional} 时返回 {@code Optional.empty()}；
 *   {@code Optional} 源值按泛型转换内部值，内部转换失败得到 {@code Optional.empty()}。</li>
 *   <li>数字时间戳绝对值小于 {@code 100000000000L} 视为秒，其余视为毫秒，统一应用于
 *   {@code Date}/{@code Calendar}/{@code java.time} 目标；该阈值无法区分 1973 年以前的毫秒值。</li>
 *   <li>枚举字符串支持精确名称、忽略大小写名称与 {@code toString()} 匹配；数字按序号匹配，
 *   越界或非整数返回 {@code null}。</li>
 *   <li>转换失败、目标集合/Map 无法实例化、或集合/Map 源转非集合/非 Map 目标时返回 {@code null}。</li>
 *   <li>目标为 {@code Dict}/{@code JSONObject} 子类时返回目标子类实例；原始 JSON 值中的对象元素归一化为 {@code Dict}。</li>
 * </ul>
 */
public class GXHutoolDataConvert {
    private static final Logger LOG = LoggerFactory.getLogger(GXHutoolDataConvert.class);
    private static final GXHutoolDataConvert INSTANCE = new GXHutoolDataConvert();

    private GXHutoolDataConvert() {
    }

    public static GXHutoolDataConvert getInstance() {
        return INSTANCE;
    }

    /**
     * Hutool {@code Converter} 静态入口，委托单例转换。
     *
     * @param type  目标类型，可为 null（为 null 时返回归一化后的 JSON 值）
     * @param value 源值，可为 null
     * @return 转换结果；失败返回 null
     */
    public static Object staticConvert(Type type, Object value) {
        return getInstance().convert(type, value);
    }

    /**
     * 按目标类型转换值。
     *
     * @param type  目标类型，可为 null（为 null 时返回归一化后的 JSON 值）
     * @param value 源值，可为 null；null 转基本类型返回默认值，转 {@code Optional} 返回空
     * @return 转换结果；失败或目标集合/Map 无法实例化时返回 null
     */
    public @Nullable Object convert(@Nullable Type type, @Nullable Object value) {
        Class<?> targetClass = GXDataConvertSupport.resolveClass(type);
        if (value == null) {
            if (targetClass == Optional.class) {
                return Optional.empty();
            }
            return targetClass != null && targetClass.isPrimitive() ? GXDataConvertSupport.primitiveDefaultValue(targetClass) : null;
        }

        if (targetClass == null) {
            return GXDataConvertSupport.normalizeJsonValue(value);
        }
        if (targetClass == Object.class) {
            return value;
        }
        if (targetClass != Optional.class && GXDataConvertSupport.isAssignableValue(targetClass, value)
                && GXDataConvertSupport.canReturnDirectly(targetClass)) {
            return value;
        }

        try {
            if (targetClass.isEnum()) {
                return GXDataConvertSupport.convertEnum(targetClass, value);
            }
            if (GXDataConvertSupport.isDateTimeType(targetClass)) {
                return GXDataConvertSupport.convertDateTime(targetClass, value);
            }
            if (targetClass == Optional.class) {
                return handleOptionalConversion(type, value);
            }
            switch (value) {
                case CharSequence charSequence -> {
                    return handleStringConversion(type, targetClass, charSequence.toString());
                }
                case IJSONTypeConverter jsonTypeConverter -> {
                    return jsonTypeConverter.toBean(type);
                }
                case Collection<?> collection -> {
                    return handleCollectionConversion(type, targetClass, collection);
                }
                default -> {
                }
            }
            if (value.getClass().isArray()) {
                return handleArrayConversion(type, targetClass, value);
            }
            if (value instanceof Map<?, ?> map) {
                return handleMapConversion(type, targetClass, map);
            }
            if (value instanceof JSON json) {
                return json.toBean(type);
            }

            Object convertedValue = Convert.convertWithCheck(type, value, null, false);
            return convertedValue != null ? convertedValue : value;
        } catch (Exception e) {
            String sourceType = value.getClass().getName();
            String targetType = type == null ? "null" : type.getTypeName();
            LOG.debug("Type convert failed: {} -> {}, errorType={}", sourceType, targetType, e.getClass().getName());
            return null;
        }
    }

    private @Nullable Object handleOptionalConversion(@Nullable Type type, Object value) {
        if (value instanceof Optional<?> optional) {
            return optional.map(item -> convertOptionalValue(type, item));
        }
        return Optional.ofNullable(convertOptionalValue(type, value));
    }

    private @Nullable Object convertOptionalValue(@Nullable Type optionalType, Object value) {
        Type valueType = GXDataConvertSupport.getTypeArgument(optionalType, 0);
        if (valueType == null || valueType == Object.class) {
            return value;
        }
        return convert(valueType, value);
    }

    private @Nullable Object handleStringConversion(@Nullable Type type, Class<?> targetClass, String value) {
        if (CharSequenceUtil.isBlank(value)) {
            return targetClass.isPrimitive() ? GXDataConvertSupport.primitiveDefaultValue(targetClass) : null;
        }
        if (targetClass == String.class) {
            return value;
        }
        if (JSONUtil.isTypeJSONObject(value)) {
            return handleJsonObjectConversion(type, targetClass, value);
        }
        if (JSONUtil.isTypeJSONArray(value)) {
            return handleJsonArrayConversion(type, targetClass, value);
        }

        Object convertedValue = Convert.convertWithCheck(type, value, null, false);
        return convertedValue != null ? convertedValue : value;
    }

    private @Nullable Object handleJsonObjectConversion(@Nullable Type type, Class<?> targetClass, String value) {
        try {
            if (GXBaseData.class.isAssignableFrom(targetClass)) {
                return JSONUtil.toBean(value, targetClass);
            }
            if (Dict.class.isAssignableFrom(targetClass) || JSONObject.class.isAssignableFrom(targetClass) || Map.class.isAssignableFrom(targetClass)) {
                return handleMapConversion(type, targetClass, JSONUtil.toBean(value, Map.class));
            }
            return convertToJavaBean(targetClass, value);
        } catch (Exception e) {
            LOG.debug("JSON object convert failed: target={}, sourceLength={}, errorType={}",
                    targetClass.getName(), value.length(), e.getClass().getName());
            return null;
        }
    }

    private @Nullable Object convertToJavaBean(Class<?> targetClass, String value) {
        try {
            return JSONUtil.toBean(value, targetClass);
        } catch (Exception e) {
            ObjectMapper objectMapper = getObjectMapper();
            if (objectMapper == null) {
                throw e;
            }
            try {
                return objectMapper.readValue(value, targetClass);
            } catch (Exception jacksonException) {
                jacksonException.addSuppressed(e);
                throw jacksonException;
            }
        }
    }

    private @Nullable Object handleJsonArrayConversion(@Nullable Type type, Class<?> targetClass, String value) {
        if (!Collection.class.isAssignableFrom(targetClass) && !targetClass.isArray()) {
            return null;
        }
        List<?> parsedList = JSONUtil.parseArray(value);
        Type componentType = targetClass.isArray() ? targetClass.getComponentType() : GXDataConvertSupport.getTypeArgument(type, 0);
        if (componentType == null) {
            componentType = Object.class;
        }
        return convertCollectionToTarget(targetClass, parsedList, componentType);
    }

    private @Nullable ObjectMapper getObjectMapper() {
        return GXSpringContextUtils.getBean(ObjectMapper.class);
    }

    private @Nullable Object handleCollectionConversion(@Nullable Type type, Class<?> targetClass, Collection<?> sourceCollection) {
        if (!Collection.class.isAssignableFrom(targetClass) && !targetClass.isArray()) {
            return null;
        }
        Type componentType = targetClass.isArray() ? targetClass.getComponentType() : GXDataConvertSupport.getTypeArgument(type, 0);
        if (componentType == null) {
            componentType = Object.class;
        }
        return convertCollectionToTarget(targetClass, sourceCollection, componentType);
    }

    private @Nullable Object handleArrayConversion(@Nullable Type type, Class<?> targetClass, Object sourceArray) {
        if (!Collection.class.isAssignableFrom(targetClass) && !targetClass.isArray()) {
            return null;
        }
        int length = Array.getLength(sourceArray);
        List<Object> sourceList = new ArrayList<>(length);
        for (int i = 0; i < length; i++) {
            sourceList.add(Array.get(sourceArray, i));
        }
        return handleCollectionConversion(type, targetClass, sourceList);
    }

    private @Nullable Object convertCollectionToTarget(Class<?> targetClass, Collection<?> sourceCollection, @Nullable Type componentType) {
        Type effectiveComponentType = componentType == null ? Object.class : componentType;
        Class<?> componentClass = GXDataConvertSupport.resolveClass(effectiveComponentType);
        if (componentClass == null) {
            componentClass = Object.class;
        }
        if (targetClass.isArray()) {
            Object resultArray = Array.newInstance(componentClass, sourceCollection.size());
            int index = 0;
            for (Object item : sourceCollection) {
                Object convertedItem = componentClass == Object.class
                        ? GXDataConvertSupport.normalizeJsonValue(item)
                        : convert(effectiveComponentType, item);
                if (convertedItem == null && componentClass.isPrimitive()) {
                    convertedItem = GXDataConvertSupport.primitiveDefaultValue(componentClass);
                }
                Array.set(resultArray, index++, convertedItem);
            }
            return resultArray;
        }

        Collection<Object> targetCollection = GXDataConvertSupport.newTargetCollection(targetClass, sourceCollection.size(), effectiveComponentType);
        if (targetCollection == null) {
            LOG.debug("Cannot instantiate target collection type: {}", targetClass.getName());
            return null;
        }
        for (Object item : sourceCollection) {
            Object convertedItem = componentClass == Object.class
                    ? GXDataConvertSupport.normalizeJsonValue(item)
                    : convert(effectiveComponentType, item);
            if (GXDataConvertSupport.rejectsNullElements(targetCollection) && convertedItem == null) {
                continue;
            }
            if (GXDataConvertSupport.requiresComparableElements(targetCollection)
                    && convertedItem != null && !(convertedItem instanceof Comparable<?>)) {
                convertedItem = convertedItem.toString();
            }
            targetCollection.add(convertedItem);
        }
        return targetCollection;
    }

    /**
     * 将 {@code Dict} 转为目标类型。
     *
     * @param targetClass 目标类型，不可为 null
     * @param value       源 {@code Dict}，可为 null（null 转基本类型返回默认值，其余返回 null）
     * @return 转换结果；转换失败返回 null
     * @throws IllegalArgumentException targetClass 为 null 时抛出
     */
    public <T> @Nullable T convert(Class<T> targetClass, @Nullable Dict value) {
        if (targetClass == null) {
            throw new IllegalArgumentException("Target type must not be null");
        }
        if (value == null) {
            @SuppressWarnings("unchecked")
            T defaultValue = targetClass.isPrimitive() ? (T) GXDataConvertSupport.primitiveDefaultValue(targetClass) : null;
            return defaultValue;
        }
        try {
            ObjectMapper objectMapper = getObjectMapper();
            if (objectMapper != null) {
                return objectMapper.convertValue(value, targetClass);
            }
            return BeanUtil.toBean(value, targetClass, CopyOptions.create().setConverter(GXHutoolDataConvert::staticConvert));
        } catch (Exception e) {
            LOG.debug("Dict convert to {} failed: errorType={}", targetClass.getName(), e.getClass().getName());
            return null;
        }
    }

    private @Nullable Object handleMapConversion(@Nullable Type type, Class<?> targetClass, Map<?, ?> sourceMap) {
        if (Dict.class.isAssignableFrom(targetClass)) {
            Dict dict = targetClass == Dict.class ? Dict.create() : newDictInstance(targetClass);
            if (dict == null) {
                return null;
            }
            sourceMap.forEach((k, v) -> {
                if (k != null) {
                    dict.set(k.toString(), GXDataConvertSupport.normalizeJsonValue(v));
                }
            });
            return dict;
        }
        if (JSONObject.class.isAssignableFrom(targetClass)) {
            JSONObject parsed = JSONUtil.parseObj(sourceMap);
            if (targetClass == JSONObject.class) {
                return parsed;
            }
            JSONObject jsonObject = newJsonObjectInstance(targetClass);
            if (jsonObject == null) {
                return null;
            }
            parsed.forEach((k, v) -> {
                if (k != null) {
                    jsonObject.set(String.valueOf(k), v);
                }
            });
            return jsonObject;
        }
        if (!targetClass.isInterface() && !Map.class.isAssignableFrom(targetClass)) {
            return BeanUtil.toBean(sourceMap, targetClass, CopyOptions.create().setConverter(GXHutoolDataConvert::staticConvert));
        }
        if (!Map.class.isAssignableFrom(targetClass)) {
            return null;
        }

        Type keyType = GXDataConvertSupport.getTypeArgument(type, 0);
        Type valueType = GXDataConvertSupport.getTypeArgument(type, 1);
        Class<?> keyClass = keyType == null ? Object.class : Objects.requireNonNullElse(GXDataConvertSupport.resolveClass(keyType), Object.class);
        Class<?> valueClass = valueType == null ? Object.class : Objects.requireNonNullElse(GXDataConvertSupport.resolveClass(valueType), Object.class);
        Map<Object, Object> resultMap = GXDataConvertSupport.newTargetMap(targetClass, sourceMap.size(), keyType);
        if (resultMap == null) {
            LOG.debug("Cannot instantiate target map type: {}", targetClass.getName());
            return null;
        }

        for (Map.Entry<?, ?> entry : sourceMap.entrySet()) {
            Object convertedKey = keyClass == Object.class ? entry.getKey() : convert(keyType, entry.getKey());
            Object convertedValue = valueClass == Object.class
                    ? GXDataConvertSupport.normalizeJsonValue(entry.getValue())
                    : convert(valueType, entry.getValue());
            if (resultMap instanceof SortedMap<?, ?> && convertedKey != null && !(convertedKey instanceof Comparable<?>)) {
                convertedKey = convertedKey.toString();
            }
            if (GXDataConvertSupport.rejectsNullEntries(resultMap, convertedKey, convertedValue)) {
                continue;
            }
            resultMap.put(convertedKey, convertedValue);
        }
        return resultMap;
    }

    private @Nullable Dict newDictInstance(Class<?> targetClass) {
        Object instance = ReflectUtil.newInstanceIfPossible(targetClass);
        if (instance instanceof Dict dict) {
            return dict;
        }
        LOG.debug("Cannot instantiate target Dict type: {}", targetClass.getName());
        return null;
    }

    private @Nullable JSONObject newJsonObjectInstance(Class<?> targetClass) {
        Object instance = ReflectUtil.newInstanceIfPossible(targetClass);
        if (instance instanceof JSONObject jsonObject) {
            return jsonObject;
        }
        LOG.debug("Cannot instantiate target JSONObject type: {}", targetClass.getName());
        return null;
    }
}

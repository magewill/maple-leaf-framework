package cn.maple.core.framework.convert;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.convert.Convert;
import cn.hutool.core.util.ReflectUtil;
import cn.hutool.json.JSONUtil;
import cn.maple.core.framework.exception.GXBusinessException;
import com.google.common.reflect.TypeToken;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cglib.beans.BeanCopier;
import org.springframework.cglib.core.Converter;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * 基于 Spring CGLIB {@link Converter} 的属性转换器。
 *
 * <p>转换规则：</p>
 * <ul>
 *   <li>{@code context} 约定为 setter 方法名；{@link BeanCopier} 传入 {@code "set" + propertyName}，
 *   直接调用需要解析属性泛型时请使用相同形态。</li>
 *   <li>数字时间戳绝对值小于 {@code 100000000000L} 视为秒，其余视为毫秒；该阈值无法区分
 *   1973 年以前的毫秒值与秒值，调用方需明确数据单位。</li>
 *   <li>转换失败、目标集合/Map 无法实例化、或集合/Map 源转非集合/非 Map 目标时返回 {@code null} 并记录日志。</li>
 *   <li>空值转基本类型返回默认值；目标为 {@code Optional} 时返回 {@code Optional.empty()}。</li>
 *   <li>属性泛型优先按 setter/getter 方法签名解析，其次按字段泛型；支持继承泛型类型变量。</li>
 *   <li>复杂 Bean 的 Map 源、JSON 对象字符串源委托 {@link GXHutoolDataConvert} 处理；
 *   原始 {@code Map} 目标默认返回无序 {@code HashMap}，需要顺序请声明 {@code LinkedHashMap}。</li>
 * </ul>
 */
@Slf4j
public class GXCGLibDataConvert implements Converter {
    /**
     * 转换器缓存：以目标类型为 {@link ClassValue} 槽位。
     *
     * <p>不能用弱键 Map：缓存值（本类 → {@link ClassMetadata} → 字段类型）会经
     * {@link Field#getDeclaringClass()} 强引用回键本身，弱键因此永远等不到回收。
     * 改用 {@link ClassValue} 后条目生命周期由目标类绑定，类卸载时一并释放。</p>
     */
    private static final ClassValue<GXCGLibDataConvert> CONVERTER_CACHE = new ClassValue<>() {
        @Override
        protected GXCGLibDataConvert computeValue(Class<?> type) {
            return new GXCGLibDataConvert(type);
        }
    };

    /** 字段/属性元数据缓存：原因同 {@link #CONVERTER_CACHE}，值里的 {@link Field} 反向强引用目标类。 */
    private static final ClassValue<ClassMetadata> CLASS_METADATA_CACHE = new ClassValue<>() {
        @Override
        protected ClassMetadata computeValue(Class<?> type) {
            return buildClassMetadata(type);
        }
    };

    /**
     * {@link BeanCopier} 缓存：以源类型为 {@link ClassValue} 槽位、目标类型为槽内强引用键。
     *
     * <p>槽内键必须强引用：{@code BeanCopier.create} 会生成字节码，重复生成会持续推高 metaspace。
     * 同一类型对只生成一次，条目随源类型卸载释放。</p>
     */
    private static final ClassValue<ConcurrentMap<Class<?>, BeanCopier>> BEAN_COPIER_CACHE = new ClassValue<>() {
        @Override
        protected ConcurrentMap<Class<?>, BeanCopier> computeValue(Class<?> type) {
            return new ConcurrentHashMap<>(8);
        }
    };

    private static final Map<String, String> SETTER_PROPERTY_CACHE = new ConcurrentHashMap<>(256);

    private final ClassMetadata classMetadata;

    private GXCGLibDataConvert(Class<?> targetClass) {
        this.classMetadata = CLASS_METADATA_CACHE.get(targetClass);
    }

    /**
     * 获取绑定到目标类型的转换器，结果按目标类型缓存。
     *
     * @param targetClass 目标类型，不可为 null
     * @return 共享的转换器实例
     * @throws GXBusinessException targetClass 为 null 时抛出
     */
    public static GXCGLibDataConvert getConverter(Class<?> targetClass) {
        if (targetClass == null) {
            throw new GXBusinessException("targetClass must not be null");
        }
        return CONVERTER_CACHE.get(targetClass);
    }

    private static BeanCopier getBeanCopier(Class<?> sourceClass, Class<?> targetClass) {
        return BEAN_COPIER_CACHE.get(sourceClass).computeIfAbsent(targetClass,
                key -> BeanCopier.create(sourceClass, key, true));
    }

    private static ClassMetadata buildClassMetadata(Class<?> clazz) {
        if (clazz == null || shouldSkipMetadata(clazz)) {
            return ClassMetadata.EMPTY;
        }
        try {
            TypeToken<?> typeToken = TypeToken.of(clazz);
            Field[] fields = ReflectUtil.getFields(clazz);
            Map<String, Type> fieldTypeCache = new HashMap<>(Math.max(16, fields.length * 2));
            for (Field field : fields) {
                if (Modifier.isStatic(field.getModifiers())) {
                    continue;
                }
                fieldTypeCache.putIfAbsent(field.getName(), typeToken.resolveType(field.getGenericType()).getType());
            }
            // 方法按签名排序，避免 getMethods() 顺序差异导致重载 setter 选择不稳定；setter 优先于 getter
            Method[] methods = clazz.getMethods();
            Arrays.sort(methods, Comparator.comparing(Method::toGenericString));
            Map<String, List<Type>> accessorTypeCache = new HashMap<>(Math.max(16, methods.length));
            for (Method method : methods) {
                if (Modifier.isStatic(method.getModifiers()) || method.getDeclaringClass() == Object.class) {
                    continue;
                }
                String methodName = method.getName();
                if (methodName.startsWith("set") && methodName.length() > 3 && method.getParameterCount() == 1) {
                    addAccessorType(accessorTypeCache, normalizePropertyName(methodName.substring(3)),
                            typeToken.resolveType(method.getGenericParameterTypes()[0]).getType());
                }
            }
            for (Method method : methods) {
                if (Modifier.isStatic(method.getModifiers()) || method.getDeclaringClass() == Object.class) {
                    continue;
                }
                String methodName = method.getName();
                if (methodName.startsWith("get") && methodName.length() > 3 && method.getParameterCount() == 0
                        && method.getReturnType() != void.class) {
                    addAccessorType(accessorTypeCache, normalizePropertyName(methodName.substring(3)),
                            typeToken.resolveType(method.getGenericReturnType()).getType());
                } else if (methodName.startsWith("is") && methodName.length() > 2 && method.getParameterCount() == 0
                        && (method.getReturnType() == boolean.class || method.getReturnType() == Boolean.class)) {
                    addAccessorType(accessorTypeCache, normalizePropertyName(methodName.substring(2)),
                            typeToken.resolveType(method.getGenericReturnType()).getType());
                }
            }
            Map<String, List<Type>> unmodifiableAccessorTypes = new HashMap<>(accessorTypeCache.size());
            accessorTypeCache.forEach((property, types) -> unmodifiableAccessorTypes.put(property, List.copyOf(types)));
            return new ClassMetadata(Collections.unmodifiableMap(fieldTypeCache), Collections.unmodifiableMap(unmodifiableAccessorTypes));
        } catch (Exception e) {
            // 带上堆栈：这里返回 EMPTY 后该类型的所有转换都会"字段全空"，只留一行 message 无法定位根因
            log.warn("Build field metadata for {} failed, fallback to empty metadata", clazz.getName(), e);
            return ClassMetadata.EMPTY;
        }
    }

    private static void addAccessorType(Map<String, List<Type>> accessorTypeCache, @Nullable String propertyName, Type type) {
        if (propertyName == null) {
            return;
        }
        List<Type> types = accessorTypeCache.computeIfAbsent(propertyName, key -> new ArrayList<>(2));
        if (!types.contains(type)) {
            types.add(type);
        }
    }

    private static boolean shouldSkipMetadata(Class<?> clazz) {
        return clazz.isPrimitive()
                || clazz.isArray()
                || clazz.isEnum()
                || clazz.isInterface()
                || Map.class.isAssignableFrom(clazz)
                || Collection.class.isAssignableFrom(clazz)
                || Number.class.isAssignableFrom(clazz)
                || Boolean.class == clazz
                || Character.class == clazz
                || CharSequence.class.isAssignableFrom(clazz)
                || GXDataConvertSupport.isDateTimeType(clazz);
    }

    private static @Nullable String normalizePropertyName(String namePart) {
        if (namePart == null || namePart.isEmpty()) {
            return null;
        }
        if (namePart.length() == 1) {
            return namePart.toLowerCase(Locale.ROOT);
        }
        if (Character.isUpperCase(namePart.charAt(0)) && Character.isLowerCase(namePart.charAt(1))) {
            return Character.toLowerCase(namePart.charAt(0)) + namePart.substring(1);
        }
        return namePart;
    }

    /**
     * 按目标类型与上下文转换属性值。
     *
     * @param sourceValue 源值，可为 null
     * @param targetClass 目标类型，可为 null（直接返回 null）
     * @param context     转换上下文；{@link BeanCopier} 传入 setter 方法名（如 {@code setItems}），
     *                    也可传 null；解析属性泛型依赖其与 setter 名一致的形态
     * @return 转换后的值；转换失败或目标集合/Map 无法实例化时返回 null
     */
    @Override
    @SuppressWarnings({"rawtypes", "unchecked"})
    public @Nullable Object convert(@Nullable Object sourceValue, Class targetClass, @Nullable Object context) {
        if (targetClass == null) {
            return null;
        }
        String propertyName = context instanceof String ? getPropertyName((String) context) : null;
        return convertValue(sourceValue, resolvePropertyType(propertyName, targetClass), propertyName);
    }

    private Type resolvePropertyType(@Nullable String propertyName, Class<?> targetClass) {
        if (propertyName == null) {
            return targetClass;
        }
        List<Type> accessorTypes = classMetadata.accessorTypeCache().get(propertyName);
        if (accessorTypes != null) {
            for (Type accessorType : accessorTypes) {
                if (GXDataConvertSupport.resolveClass(accessorType) == targetClass) {
                    return accessorType;
                }
            }
            for (Type accessorType : accessorTypes) {
                if (isAssignablePropertyType(accessorType, targetClass)) {
                    return accessorType;
                }
            }
        }
        Type fieldType = classMetadata.fieldTypeCache().get(propertyName);
        return isAssignablePropertyType(fieldType, targetClass) ? fieldType : targetClass;
    }

    private boolean isAssignablePropertyType(@Nullable Type propertyType, Class<?> targetClass) {
        if (propertyType == null) {
            return false;
        }
        Class<?> propertyClass = GXDataConvertSupport.resolveClass(propertyType);
        return propertyClass != null && targetClass.isAssignableFrom(propertyClass);
    }

    private @Nullable Object convertValue(@Nullable Object sourceValue, Type targetType, @Nullable String propertyName) {
        Class<?> targetClass = resolveClass(targetType, Object.class);
        if (sourceValue == null) {
            if (targetClass == Optional.class) {
                return Optional.empty();
            }
            return targetClass.isPrimitive() ? GXDataConvertSupport.primitiveDefaultValue(targetClass) : null;
        }

        Class<?> sourceClass = sourceValue.getClass();
        if (targetClass == Object.class) {
            return sourceValue;
        }
        if (targetClass != Optional.class && GXDataConvertSupport.isAssignableValue(targetClass, sourceValue)
                && GXDataConvertSupport.canReturnDirectly(targetClass)) {
            return sourceValue;
        }

        try {
            if (targetClass.isEnum()) {
                return GXDataConvertSupport.convertEnum(targetClass, sourceValue);
            }
            if (GXDataConvertSupport.isDateTimeType(targetClass)) {
                return GXDataConvertSupport.convertDateTime(targetClass, sourceValue);
            }
            if (targetClass == Optional.class) {
                return handleOptionalConversion(targetType, sourceValue);
            }
            if (sourceValue instanceof CharSequence charSequence) {
                return handleStringSourceConversion(targetType, targetClass, charSequence.toString());
            }
            if (sourceValue instanceof Collection<?> collection) {
                return handleCollectionSourceConversion(targetType, targetClass, collection);
            }
            if (sourceClass.isArray()) {
                return handleArraySourceConversion(targetType, targetClass, sourceValue);
            }
            if (sourceValue instanceof Map<?, ?> map) {
                return handleMapSourceConversion(targetType, targetClass, map);
            }
            if (isComplexBean(sourceClass) && (isComplexBean(targetClass) || Map.class.isAssignableFrom(targetClass))) {
                if (Map.class.isAssignableFrom(targetClass)) {
                    return handleMapSourceConversion(targetType, targetClass, BeanUtil.beanToMap(sourceValue));
                }
                Object targetInstance = ReflectUtil.newInstanceIfPossible(targetClass);
                if (targetInstance == null) {
                    log.warn("Cannot instantiate target bean {}", targetClass.getName());
                    return null;
                }
                getBeanCopier(sourceClass, targetClass).copy(sourceValue, targetInstance, getConverter(targetClass));
                return targetInstance;
            }

            Object convertedValue = Convert.convertWithCheck(targetType, sourceValue, null, false);
            if (convertedValue != null && (targetClass.isInstance(convertedValue) || GXDataConvertSupport.isAssignableValue(targetClass, convertedValue))) {
                return convertedValue;
            }
            return null;
        } catch (Exception e) {
            log.warn("Convert property [{}] from {} to {} failed: {}",
                    propertyName != null ? propertyName : "N/A",
                    sourceClass.getName(),
                    targetClass.getName(),
                    e.getClass().getName());
            return null;
        }
    }

    private static @Nullable String getPropertyName(@Nullable String setterName) {
        if (setterName == null) {
            return null;
        }
        return SETTER_PROPERTY_CACHE.computeIfAbsent(setterName, key -> {
            if (key.startsWith("set") && key.length() > 3) {
                String propertyName = normalizePropertyName(key.substring(3));
                return propertyName == null ? key : propertyName;
            }
            return key;
        });
    }

    private boolean isComplexBean(Class<?> clazz) {
        return clazz != null
                && !clazz.isPrimitive()
                && !clazz.isArray()
                && !clazz.isEnum()
                && !clazz.isInterface()
                && !Number.class.isAssignableFrom(clazz)
                && !Boolean.class.isAssignableFrom(clazz)
                && !Character.class.isAssignableFrom(clazz)
                && !CharSequence.class.isAssignableFrom(clazz)
                && !GXDataConvertSupport.isDateTimeType(clazz)
                && !Map.class.isAssignableFrom(clazz)
                && !Collection.class.isAssignableFrom(clazz);
    }

    private @Nullable Object handleOptionalConversion(Type targetType, Object sourceValue) {
        Type valueType = GXDataConvertSupport.getTypeArgument(targetType, 0);
        if (sourceValue instanceof Optional<?> optional) {
            return optional.map(item -> convertOptionalItem(item, valueType));
        }
        return Optional.ofNullable(convertOptionalItem(sourceValue, valueType));
    }

    private @Nullable Object convertOptionalItem(@Nullable Object value, @Nullable Type valueType) {
        if (valueType == null || valueType == Object.class) {
            return value;
        }
        return convertValue(value, valueType, null);
    }

    private @Nullable Object handleStringSourceConversion(Type targetType, Class<?> targetClass, String sourceValueStr) {
        if (String.class.equals(targetClass)) {
            return sourceValueStr;
        }
        if (JSONUtil.isTypeJSONObject(sourceValueStr)) {
            return handleJsonObjectStringConversion(targetType, targetClass, sourceValueStr);
        }
        if (JSONUtil.isTypeJSONArray(sourceValueStr)) {
            return handleJsonArrayStringConversion(targetType, targetClass, sourceValueStr);
        }
        return Convert.convertWithCheck(targetType, sourceValueStr, null, false);
    }

    private @Nullable Object handleJsonObjectStringConversion(Type targetType, Class<?> targetClass, String jsonObjectStr) {
        try {
            if (Map.class.isAssignableFrom(targetClass)) {
                Map<?, ?> intermediateMap = JSONUtil.toBean(jsonObjectStr, Map.class);
                return handleMapSourceConversion(targetType, targetClass, intermediateMap);
            }
            if (isComplexBean(targetClass)) {
                return GXHutoolDataConvert.staticConvert(targetType, jsonObjectStr);
            }
            return Convert.convertWithCheck(targetType, jsonObjectStr, null, false);
        } catch (Exception e) {
            log.warn("Convert JSON object string to {} failed: {}", targetClass.getName(), e.getClass().getName());
            return null;
        }
    }

    private @Nullable Object handleJsonArrayStringConversion(Type targetType, Class<?> targetClass, String jsonArrayStr) {
        if (!Collection.class.isAssignableFrom(targetClass) && !targetClass.isArray()) {
            return null;
        }
        Type targetComponentType = resolveComponentType(targetType, targetClass);
        try {
            List<?> parsedList = JSONUtil.parseArray(jsonArrayStr);
            return convertElementsToTarget(targetClass, targetComponentType, parsedList);
        } catch (Exception e) {
            log.warn("Convert JSON array string to {} failed: {}", targetClass.getName(), e.getClass().getName());
            return null;
        }
    }

    private @Nullable Object handleCollectionSourceConversion(Type targetType, Class<?> targetClass, Collection<?> sourceCollection) {
        if (!Collection.class.isAssignableFrom(targetClass) && !targetClass.isArray()) {
            return null;
        }
        Type targetComponentType = resolveComponentType(targetType, targetClass);
        return convertElementsToTarget(targetClass, targetComponentType, sourceCollection);
    }

    private @Nullable Object handleArraySourceConversion(Type targetType, Class<?> targetClass, Object sourceArray) {
        int length = Array.getLength(sourceArray);
        List<Object> sourceList = new ArrayList<>(length);
        for (int i = 0; i < length; i++) {
            sourceList.add(Array.get(sourceArray, i));
        }
        return handleCollectionSourceConversion(targetType, targetClass, sourceList);
    }

    private @Nullable Type resolveComponentType(Type targetType, Class<?> targetClass) {
        if (targetClass.isArray()) {
            return targetClass.getComponentType();
        }
        return GXDataConvertSupport.getTypeArgument(targetType, 0);
    }

    private @Nullable Object convertElementsToTarget(Class<?> targetClass, @Nullable Type targetComponentType, Collection<?> sourceCollection) {
        Type effectiveComponentType = targetComponentType == null ? Object.class : targetComponentType;
        Class<?> targetComponentClass = resolveClass(effectiveComponentType, Object.class);
        if (targetClass.isArray()) {
            Object resultArray = Array.newInstance(targetComponentClass, sourceCollection.size());
            int i = 0;
            for (Object sourceItem : sourceCollection) {
                Object convertedItem = convertElement(sourceItem, effectiveComponentType, targetComponentClass);
                if (convertedItem == null && targetComponentClass.isPrimitive()) {
                    convertedItem = GXDataConvertSupport.primitiveDefaultValue(targetComponentClass);
                }
                Array.set(resultArray, i++, convertedItem);
            }
            return resultArray;
        }

        Collection<Object> resultCollection = GXDataConvertSupport.newTargetCollection(targetClass, sourceCollection.size(), effectiveComponentType);
        if (resultCollection == null) {
            log.warn("Cannot instantiate target collection type {}", targetClass.getName());
            return null;
        }
        for (Object sourceItem : sourceCollection) {
            Object convertedItem = convertElement(sourceItem, effectiveComponentType, targetComponentClass);
            if (GXDataConvertSupport.rejectsNullElements(resultCollection) && convertedItem == null) {
                continue;
            }
            if (GXDataConvertSupport.requiresComparableElements(resultCollection)
                    && convertedItem != null && !(convertedItem instanceof Comparable<?>)) {
                convertedItem = convertedItem.toString();
            }
            resultCollection.add(convertedItem);
        }
        return resultCollection;
    }

    private @Nullable Object convertElement(@Nullable Object sourceItem, Type componentType, Class<?> componentClass) {
        if (componentClass == Object.class) {
            return GXDataConvertSupport.normalizeJsonValue(sourceItem);
        }
        return convertValue(sourceItem, componentType, null);
    }

    private @Nullable Object handleMapSourceConversion(Type targetType, Class<?> targetClass, Map<?, ?> sourceMap) {
        if (isComplexBean(targetClass)) {
            return GXHutoolDataConvert.staticConvert(targetType, sourceMap);
        }
        if (!Map.class.isAssignableFrom(targetClass)) {
            return null;
        }

        Type targetKeyType = GXDataConvertSupport.getTypeArgument(targetType, 0);
        Type targetValueType = GXDataConvertSupport.getTypeArgument(targetType, 1);
        Class<?> targetKeyClass = resolveClass(targetKeyType, Object.class);
        Class<?> targetValueClass = resolveClass(targetValueType, Object.class);
        Map<Object, Object> resultMap = GXDataConvertSupport.newTargetMap(targetClass, sourceMap.size(), targetKeyType);
        if (resultMap == null) {
            log.warn("Cannot instantiate target map type {}", targetClass.getName());
            return null;
        }

        for (Map.Entry<?, ?> entry : sourceMap.entrySet()) {
            Object sourceKey = entry.getKey();
            Object sourceValue = entry.getValue();
            Object convertedKey = (targetKeyType == null || targetKeyClass == Object.class)
                    ? sourceKey
                    : convertValue(sourceKey, targetKeyType, null);
            Object convertedValue = (targetValueType == null || targetValueClass == Object.class)
                    ? GXDataConvertSupport.normalizeJsonValue(sourceValue)
                    : convertValue(sourceValue, targetValueType, null);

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

    private Class<?> resolveClass(@Nullable Type type, Class<?> defaultClass) {
        Class<?> resolvedClass = GXDataConvertSupport.resolveClass(type);
        return resolvedClass != null ? resolvedClass : defaultClass;
    }

    private record ClassMetadata(Map<String, Type> fieldTypeCache, Map<String, List<Type>> accessorTypeCache) {
        private static final ClassMetadata EMPTY = new ClassMetadata(Collections.emptyMap(), Collections.emptyMap());
    }
}

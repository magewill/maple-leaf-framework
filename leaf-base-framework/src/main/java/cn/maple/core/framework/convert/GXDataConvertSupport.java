package cn.maple.core.framework.convert;

import cn.hutool.core.convert.Convert;
import cn.hutool.core.date.DateUtil;
import cn.hutool.core.lang.Dict;
import cn.hutool.core.util.ReflectUtil;
import cn.hutool.core.util.TypeUtil;
import cn.hutool.json.JSONObject;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Type;
import java.time.temporal.Temporal;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collection;
import java.util.Date;
import java.util.Deque;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Hashtable;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.NavigableSet;
import java.util.PriorityQueue;
import java.util.Queue;
import java.util.Set;
import java.util.SortedMap;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.PriorityBlockingQueue;

/**
 * {@link GXCGLibDataConvert} 与 {@link GXHutoolDataConvert} 共享的转换规则。
 *
 * <p>两份转换器此前各自维护日期、枚举、集合/Map 目标实例化与 JSON 归一化逻辑，
 * 已出现同输入结果不一致与目标接口返回不兼容实现的问题；统一收口到这里，
 * 避免后续继续漂移。</p>
 */
@Slf4j
final class GXDataConvertSupport {
    private static final long SECONDS_TIMESTAMP_UPPER_BOUND = 100000000000L;
    private static final long MILLIS_PER_SECOND = 1000L;

    private GXDataConvertSupport() {
        throw new AssertionError("GXDataConvertSupport must not be instantiated");
    }

    static boolean isDateTimeType(Class<?> targetClass) {
        return Date.class.isAssignableFrom(targetClass)
                || Calendar.class.isAssignableFrom(targetClass)
                || Temporal.class.isAssignableFrom(targetClass);
    }

    static boolean isAssignableValue(Class<?> targetClass, @Nullable Object value) {
        if (value == null) {
            return !targetClass.isPrimitive();
        }
        if (targetClass.isInstance(value)) {
            return true;
        }
        Class<?> wrapperClass = primitiveToWrapper(targetClass);
        return wrapperClass != targetClass && wrapperClass.isInstance(value);
    }

    static boolean canReturnDirectly(Class<?> targetClass) {
        return !Collection.class.isAssignableFrom(targetClass)
                && !Map.class.isAssignableFrom(targetClass)
                && !targetClass.isArray();
    }

    private static Class<?> primitiveToWrapper(Class<?> targetClass) {
        if (!targetClass.isPrimitive()) {
            return targetClass;
        }
        if (targetClass == int.class) return Integer.class;
        if (targetClass == long.class) return Long.class;
        if (targetClass == boolean.class) return Boolean.class;
        if (targetClass == double.class) return Double.class;
        if (targetClass == float.class) return Float.class;
        if (targetClass == short.class) return Short.class;
        if (targetClass == byte.class) return Byte.class;
        if (targetClass == char.class) return Character.class;
        if (targetClass == void.class) return Void.class;
        return targetClass;
    }

    static @Nullable Object primitiveDefaultValue(Class<?> primitiveClass) {
        if (primitiveClass == boolean.class) return false;
        if (primitiveClass == char.class) return '\0';
        if (primitiveClass == byte.class) return (byte) 0;
        if (primitiveClass == short.class) return (short) 0;
        if (primitiveClass == int.class) return 0;
        if (primitiveClass == long.class) return 0L;
        if (primitiveClass == float.class) return 0F;
        if (primitiveClass == double.class) return 0D;
        return null;
    }

    static @Nullable Class<?> resolveClass(@Nullable Type type) {
        if (type instanceof Class<?> clazz) {
            return clazz;
        }
        return type == null ? null : TypeUtil.getClass(type);
    }

    static @Nullable Type getTypeArgument(@Nullable Type type, int index) {
        return type == null ? null : TypeUtil.getTypeArgument(type, index);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    static @Nullable Object convertEnum(Class<?> targetClass, Object value) {
        if (targetClass.isInstance(value)) {
            return value;
        }
        Object[] enumConstants = targetClass.getEnumConstants();
        if (enumConstants == null || enumConstants.length == 0) {
            return null;
        }
        if (value instanceof CharSequence charSequence) {
            String enumName = charSequence.toString().trim();
            if (enumName.isEmpty()) {
                return null;
            }
            try {
                return Enum.valueOf((Class<Enum>) targetClass, enumName);
            } catch (IllegalArgumentException ignored) {
                for (Object enumConstant : enumConstants) {
                    if (((Enum<?>) enumConstant).name().equalsIgnoreCase(enumName) || enumConstant.toString().equals(enumName)) {
                        return enumConstant;
                    }
                }
                return null;
            }
        }
        if (value instanceof Number number) {
            long ordinal = number.longValue();
            if (ordinal < 0 || ordinal >= enumConstants.length) {
                return null;
            }
            double doubleValue = number.doubleValue();
            if (Double.isNaN(doubleValue) || Double.isInfinite(doubleValue) || doubleValue != (double) ordinal) {
                return null;
            }
            return enumConstants[(int) ordinal];
        }
        if (value.getClass().isEnum()) {
            try {
                return Enum.valueOf((Class<Enum>) targetClass, ((Enum<?>) value).name());
            } catch (IllegalArgumentException ignored) {
                return null;
            }
        }
        return null;
    }

    /**
     * 日期时间转换。
     *
     * <p>数字入参统一先按时间戳归一化：绝对值小于 {@code 100000000000L} 视为秒并乘以 1000，
     * 其余视为毫秒；归一化后再转换到 {@code Date}/{@code Calendar}/{@code java.time} 等目标。
     * 该阈值无法区分 1973 年以前的毫秒值与秒值，调用方应明确数据单位。</p>
     */
    static @Nullable Object convertDateTime(Class<?> targetClass, Object value) {
        try {
            if (value instanceof Date dateValue) {
                if (targetClass == Date.class) {
                    return dateValue;
                }
                if (targetClass == Calendar.class) {
                    Calendar calendar = Calendar.getInstance();
                    calendar.setTime(dateValue);
                    return calendar;
                }
            }
            if (value instanceof Calendar calendarValue) {
                if (targetClass == Calendar.class) {
                    return calendarValue;
                }
                if (targetClass == Date.class) {
                    return calendarValue.getTime();
                }
            }
            if (value instanceof CharSequence charSequence) {
                String text = charSequence.toString().trim();
                if (text.isEmpty()) {
                    return null;
                }
                Date date = DateUtil.parse(text);
                if (targetClass == Date.class) {
                    return date;
                }
                if (targetClass == Calendar.class) {
                    Calendar calendar = Calendar.getInstance();
                    calendar.setTime(date);
                    return calendar;
                }
            }
            if (value instanceof Number number) {
                long timestamp = number.longValue();
                if (timestamp > -SECONDS_TIMESTAMP_UPPER_BOUND && timestamp < SECONDS_TIMESTAMP_UPPER_BOUND) {
                    timestamp *= MILLIS_PER_SECOND;
                }
                Date date = new Date(timestamp);
                if (targetClass == Date.class) {
                    return date;
                }
                if (targetClass == Calendar.class) {
                    Calendar calendar = Calendar.getInstance();
                    calendar.setTime(date);
                    return calendar;
                }
                return Convert.convertWithCheck(targetClass, date, null, false);
            }
            return Convert.convertWithCheck(targetClass, value, null, false);
        } catch (Exception e) {
            log.debug("Date/time convert failed: {} -> {}, errorType={}",
                    value.getClass().getName(), targetClass.getName(), e.getClass().getName());
            return null;
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static @Nullable Collection<Object> newTargetCollection(Class<?> targetClass, int size, @Nullable Type componentType) {
        if (targetClass == List.class || targetClass == Collection.class || targetClass == ArrayList.class) {
            return new ArrayList<>(size);
        }
        if (targetClass == Set.class || targetClass == HashSet.class) {
            return new HashSet<>(size);
        }
        if (targetClass == LinkedHashSet.class) {
            return new LinkedHashSet<>(size);
        }
        if (targetClass == SortedSet.class || targetClass == NavigableSet.class || targetClass == TreeSet.class) {
            return new TreeSet<>();
        }
        if (targetClass == Queue.class || targetClass == Deque.class || targetClass == ArrayDeque.class) {
            return new ArrayDeque<>(size);
        }
        if (targetClass == EnumSet.class) {
            Class<?> enumClass = resolveClass(componentType);
            if (enumClass == null || !enumClass.isEnum()) {
                return null;
            }
            return (Collection<Object>) (Collection) EnumSet.noneOf((Class) enumClass);
        }
        Object instance = ReflectUtil.newInstanceIfPossible(targetClass);
        if (targetClass.isInstance(instance)) {
            return (Collection<Object>) instance;
        }
        return null;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static @Nullable Map<Object, Object> newTargetMap(Class<?> targetClass, int size, @Nullable Type keyType) {
        if (targetClass == Map.class || targetClass == HashMap.class) {
            return new HashMap<>(size);
        }
        if (targetClass == LinkedHashMap.class) {
            return new LinkedHashMap<>(size);
        }
        if (targetClass == ConcurrentMap.class || targetClass == ConcurrentHashMap.class) {
            return new ConcurrentHashMap<>(size);
        }
        if (targetClass == SortedMap.class || targetClass == NavigableMap.class || targetClass == TreeMap.class) {
            return new TreeMap<>();
        }
        if (targetClass == EnumMap.class) {
            Class<?> enumClass = resolveClass(keyType);
            if (enumClass == null || !enumClass.isEnum()) {
                return null;
            }
            return (Map<Object, Object>) new EnumMap(enumClass);
        }
        Object instance = ReflectUtil.newInstanceIfPossible(targetClass);
        if (targetClass.isInstance(instance)) {
            return (Map<Object, Object>) instance;
        }
        return null;
    }

    static boolean rejectsNullEntries(Map<?, ?> map, @Nullable Object key, @Nullable Object value) {
        if (map instanceof ConcurrentMap<?, ?> || map instanceof Hashtable<?, ?>) {
            return key == null || value == null;
        }
        if (map instanceof EnumMap<?, ?> || map instanceof TreeMap<?, ?>) {
            return key == null;
        }
        return false;
    }

    static boolean rejectsNullElements(Collection<?> collection) {
        return collection instanceof ArrayDeque<?>
                || collection instanceof TreeSet<?>
                || collection instanceof PriorityQueue<?>
                || collection instanceof ConcurrentLinkedQueue<?>
                || collection instanceof ConcurrentLinkedDeque<?>
                || collection instanceof LinkedBlockingQueue<?>
                || collection instanceof LinkedBlockingDeque<?>
                || collection instanceof ArrayBlockingQueue<?>
                || collection instanceof PriorityBlockingQueue<?>;
    }

    static boolean requiresComparableElements(Collection<?> collection) {
        return collection instanceof SortedSet<?>
                || collection instanceof PriorityQueue<?>
                || collection instanceof PriorityBlockingQueue<?>;
    }

    static @Nullable Object normalizeJsonValue(@Nullable Object value) {
        if (value instanceof JSONObject jsonObject) {
            Dict dict = Dict.create();
            jsonObject.forEach((k, v) -> dict.set(k, normalizeJsonValue(v)));
            return dict;
        }
        if (value instanceof Collection<?> collection) {
            List<Object> list = new ArrayList<>(collection.size());
            for (Object item : collection) {
                list.add(normalizeJsonValue(item));
            }
            return list;
        }
        if (value instanceof Map<?, ?> map && !(value instanceof Dict)) {
            Map<Object, Object> normalized = new LinkedHashMap<>(map.size());
            map.forEach((k, v) -> normalized.put(k, normalizeJsonValue(v)));
            return normalized;
        }
        return value;
    }
}

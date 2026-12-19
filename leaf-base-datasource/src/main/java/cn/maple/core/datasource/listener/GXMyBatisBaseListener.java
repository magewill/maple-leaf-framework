package cn.maple.core.datasource.listener;

import cn.hutool.core.convert.Convert;
import cn.hutool.core.lang.Dict;
import cn.hutool.core.lang.TypeReference;
import cn.hutool.core.text.CharSequenceUtil;
import cn.hutool.core.util.TypeUtil;
import cn.maple.core.datasource.aspect.mybatis.support.GXMyBatisListenerMetrics;
import cn.maple.core.datasource.aspect.mybatis.support.GXMyBatisListenerTaskContext;
import cn.maple.core.datasource.constant.GXMyBatisEventConstant;
import cn.maple.core.datasource.event.GXMyBatisModelDeleteEvent;
import cn.maple.core.datasource.event.GXMyBatisModelDeleteSoftEvent;
import cn.maple.core.datasource.event.GXMyBatisModelSaveBatchEntityEvent;
import cn.maple.core.datasource.event.GXMyBatisModelSaveEntityEvent;
import cn.maple.core.datasource.event.GXMyBatisModelUpdateEntityEvent;
import cn.maple.core.datasource.event.GXMyBatisModelUpdateFieldEvent;
import cn.maple.core.datasource.event.GXMyBatisModelUpsertEntityEvent;
import cn.maple.core.datasource.service.GXMybatisListenerService;
import cn.maple.core.framework.event.GXBaseEvent;
import cn.maple.core.framework.exception.GXBusinessException;
import cn.maple.core.framework.lang.GXReadOnlyPayloadUtils;
import cn.maple.core.framework.util.GXSpringContextUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationContext;

import java.beans.Introspector;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.Map;
import java.util.Optional;

/**
 * Shared dispatch logic for MyBatis CRUD events.
 *
 * <p>By default each callback is isolated: a failing listener is logged and counted, the remaining
 * listeners and the business write operation are unaffected. With {@code propagate-exception=true}
 * the original exception is surfaced to the business caller as-is and subsequent listeners stop.
 * Deferred deliveries (asynchronous, or synchronous with {@code sync-after-commit=true}) are always
 * isolated regardless of the switch, because the business caller is already gone and a callback
 * failure can never terminate the executor thread (contracts/listener-callback.md).</p>
 */
@SuppressWarnings("unchecked")
interface GXMyBatisBaseListener {
    Logger LOG = LoggerFactory.getLogger(GXMyBatisBaseListener.class);

    default void listenerSaveEntity(GXMyBatisModelSaveEntityEvent<Dict> saveEntityEvent) {
        dispatch("saveEntity", saveEntityEvent, () -> {
            Dict source = saveEntityEvent.getSource();
            Class<? extends GXMybatisListenerService<?>> listenerClazz = resolveListenerClass(saveEntityEvent.getParam());
            GXMybatisListenerService<Object> listener = ListenerResolutionCache.resolveListenerBean(listenerClazz);
            listener.saveEntityListener(convertEntityPayload(listenerClazz, source));
        });
    }

    default void listenerUpdateEntity(GXMyBatisModelUpdateEntityEvent<Dict> updateEntityEvent) {
        dispatch("updateEntity", updateEntityEvent, () -> {
            Dict source = updateEntityEvent.getSource();
            Class<? extends GXMybatisListenerService<?>> listenerClazz = resolveListenerClass(updateEntityEvent.getParam());
            GXMybatisListenerService<Object> listener = ListenerResolutionCache.resolveListenerBean(listenerClazz);
            Object entityData = source.get(GXMyBatisEventConstant.ENTITY_DATA);
            listener.updateEntityListener(
                    convertUpdateEntityPayload(listenerClazz, entityData),
                    convertToDict(source.get(GXMyBatisEventConstant.KEY_VALUE_PAIRS)),
                    convertToDict(source.get(GXMyBatisEventConstant.KEY_OPERATOR_PAIRS)),
                    source.getStr(GXMyBatisEventConstant.RAW_WHERE_SQL));
        });
    }

    default void listenerUpsertEntity(GXMyBatisModelUpsertEntityEvent<Dict> upsertEntityEvent) {
        dispatch("upsertEntity", upsertEntityEvent, () -> {
            Dict source = upsertEntityEvent.getSource();
            Class<? extends GXMybatisListenerService<?>> listenerClazz = resolveListenerClass(upsertEntityEvent.getParam());
            GXMybatisListenerService<Object> listener = ListenerResolutionCache.resolveListenerBean(listenerClazz);
            // The upsert payload mirrors a save event: the source is the entity snapshot itself.
            listener.upsertEntityListener(convertEntityPayload(listenerClazz, source));
        });
    }

    default void listenerUpdateField(GXMyBatisModelUpdateFieldEvent<Dict> updateFieldEvent) {
        dispatch("updateField", updateFieldEvent, () -> {
            Dict source = updateFieldEvent.getSource();
            GXMybatisListenerService<Object> listener = resolveListener(updateFieldEvent.getParam());
            listener.updateFieldListener(convertToDict(source.getObj(GXMyBatisEventConstant.UPDATE_FIELD_DATA)),
                    convertToDict(source.get(GXMyBatisEventConstant.CONDITION_FIELD_DATA)),
                    convertToDict(source.get(GXMyBatisEventConstant.KEY_OPERATOR_PAIRS)));
        });
    }

    default void listenerDeleteSoft(GXMyBatisModelDeleteSoftEvent<Dict> deleteSoftEvent) {
        dispatch("deleteSoft", deleteSoftEvent, () -> {
            Dict source = deleteSoftEvent.getSource();
            GXMybatisListenerService<Object> listener = resolveListener(deleteSoftEvent.getParam());
            listener.deleteSoftListener(convertToDict(source));
        });
    }

    default void listenerDelete(GXMyBatisModelDeleteEvent<Dict> deleteEvent) {
        dispatch("delete", deleteEvent, () -> {
            Dict source = deleteEvent.getSource();
            GXMybatisListenerService<Object> listener = resolveListener(deleteEvent.getParam());
            listener.deleteListener(convertToDict(source));
        });
    }

    default void listenerSaveBatch(GXMyBatisModelSaveBatchEntityEvent<Dict> saveBatchEntityEvent) {
        dispatch("saveBatch", saveBatchEntityEvent, () -> {
            Dict source = saveBatchEntityEvent.getSource();
            GXMybatisListenerService<Object> listener = resolveListener(saveBatchEntityEvent.getParam());
            listener.saveBatchListener(convertToDict(source));
        });
    }

    default void listenerBatchChange(GXMyBatisModelSaveBatchEntityEvent<Dict> batchChangeEvent) {
        dispatch("batchChange", batchChangeEvent, () -> {
            Dict source = batchChangeEvent.getSource();
            GXMybatisListenerService<Object> listener = resolveListener(batchChangeEvent.getParam());
            listener.batchChangeListener(convertToDict(source));
        });
    }

    private void dispatch(String action, GXBaseEvent<Dict> event, Runnable task) {
        // Count the nesting depth around every callback so a listener that writes through an
        // annotated mapper cannot recurse without bound (spec edge case "递归触发"); the publisher
        // refuses deliveries beyond GXMyBatisListenerEventPublisher.MAX_DELIVERY_DEPTH.
        GXMyBatisListenerTaskContext.enterDelivery();
        try {
            task.run();
        } catch (Throwable throwable) {
            if (throwable instanceof VirtualMachineError virtualMachineError) {
                // JVM-level failures must reach the caller before any logging or metric update can
                // allocate memory or mask the original failure.
                throw virtualMachineError;
            }
            // Callback failures are always counted and logged exactly once here, in both switch
            // modes (T024); the publish layer must not count them again.
            GXMyBatisListenerMetrics.recordFailed();
            Dict param = event.getParam();
            boolean hasParam = param != null;
            String listenerName = hasParam ? param.getStr(GXMyBatisEventConstant.LISTENER_CLAZZ_NAME) : null;
            String operationId = hasParam ? param.getStr(GXMyBatisEventConstant.OPERATION_ID) : null;
            boolean propagate = hasParam
                    && Boolean.TRUE.equals(param.getBool(GXMyBatisEventConstant.PROPAGATE_EXCEPTION));
            boolean asyncDelivery = isAsyncDelivery(event, param);
            boolean deferredDelivery = hasParam
                    && Boolean.TRUE.equals(param.getBool(GXMyBatisEventConstant.DEFERRED_DELIVERY));
            String mode = asyncDelivery ? "async" : (deferredDelivery ? "sync-after-commit" : "sync");
            LOG.error("MyBatis listener callback failed: action={}, eventType={}, mode={}, operationId={}, listener={}, reason={}",
                    action, event.getEventType(), mode, operationId, listenerName, throwable.getMessage(), throwable);
            if (!propagate || asyncDelivery || deferredDelivery) {
                // Isolated: the failure is already counted and logged. Deferred deliveries
                // (asynchronous, or synchronous with sync-after-commit) stay isolated even when
                // propagating because the business caller is already gone and an escaping exception
                // would terminate the executor thread (contracts/listener-callback.md).
                return;
            }
            if (!hasParam) {
                if (throwable instanceof RuntimeException runtimeException) {
                    throw runtimeException;
                }
                if (throwable instanceof Error error) {
                    throw error;
                }
                throw new GXBusinessException("MyBatis listener callback failed", throwable);
            }
            // Surface as-is via the publish layer: stashing the original failure keeps the failure
            // accounting exact (callback failures counted here, delivery failures there) while the
            // business caller still observes it and the publish loop stops (T077).
            param.set(GXMyBatisEventConstant.PENDING_CALLBACK_FAILURE, throwable);
        } finally {
            GXMyBatisListenerTaskContext.exitDelivery();
        }
    }

    /**
     * Resolves whether the delivery is asynchronous. The explicit param key wins; when it is absent
     * (events published outside the framework publisher) the event type decides, so an unknown
     * delivery is never misclassified as synchronous and can never propagate an exception onto an
     * executor thread (contracts/listener-callback.md).
     */
    private boolean isAsyncDelivery(GXBaseEvent<Dict> event, @Nullable Dict param) {
        if (param != null) {
            Boolean declared = param.getBool(GXMyBatisEventConstant.ASYNC_DELIVERY);
            if (declared != null) {
                return declared;
            }
        }
        return CharSequenceUtil.startWith(event.getEventType(),
                GXMyBatisEventConstant.MYBATIS_ASYNC_EVENT + "_");
    }

    private Class<? extends GXMybatisListenerService<?>> resolveListenerClass(@Nullable Dict param) {
        Object listenerClazzValue = param == null ? null : param.getObj(GXMyBatisEventConstant.LISTENER_CLAZZ);
        if (listenerClazzValue instanceof Class<?> clazz
                && GXMybatisListenerService.class.isAssignableFrom(clazz)) {
            return (Class<? extends GXMybatisListenerService<?>>) clazz;
        }
        Class<? extends GXMybatisListenerService<?>> listenerClazz =
                Convert.convert(new TypeReference<>() {
                }, listenerClazzValue);
        if (listenerClazz == null) {
            throw new GXBusinessException("MyBatis listener class is missing");
        }
        return listenerClazz;
    }

    /**
     * Resolves the listener bean for a delivery, for callbacks that do not need the listener type.
     */
    private GXMybatisListenerService<Object> resolveListener(@Nullable Dict param) {
        return ListenerResolutionCache.resolveListenerBean(resolveListenerClass(param));
    }

    private static Dict convertToDict(@Nullable Object source) {
        if (source == null) {
            return Dict.create();
        }
        if (source instanceof Dict dict && GXReadOnlyPayloadUtils.isReadOnly(dict)) {
            // A batch payload shared by several listeners is already a read-only snapshot. Passing it
            // through the converter would rebuild a mutable Dict and silently void the read-only
            // contract at the listener entry point (contracts/event-payload.md 载荷可变性).
            return dict;
        }
        Dict dict = Convert.convert(Dict.class, source);
        return dict == null ? Dict.create() : dict;
    }

    private static @Nullable Object convertEntityPayload(
            Class<? extends GXMybatisListenerService<?>> listenerClazz, @Nullable Object source) {
        Type targetParamType = ListenerResolutionCache.targetParamType(listenerClazz);
        if (targetParamType == null || source == null) {
            return source;
        }
        return Convert.convert(targetParamType, source);
    }

    /**
     * A wrapper-only update carries an empty {@code entityData} map. Typed entity listeners receive
     * {@code null} (there is no entity), while map-shaped/raw listeners keep the empty snapshot.
     */
    private static @Nullable Object convertUpdateEntityPayload(
            Class<? extends GXMybatisListenerService<?>> listenerClazz, @Nullable Object source) {
        if (source instanceof Map<?, ?> map && map.isEmpty()) {
            Type targetParamType = ListenerResolutionCache.targetParamType(listenerClazz);
            if (targetParamType == null) {
                return source;
            }
            if (targetParamType instanceof Class<?> targetClass
                    && (targetClass == Object.class || Map.class.isAssignableFrom(targetClass))) {
                return source;
            }
            return null;
        }
        return convertEntityPayload(listenerClazz, source);
    }

    /**
     * Caches reflection metadata and Spring bean lookups per listener class. Bean lookups are only
     * cached when an ApplicationContext is active and are scoped to that context identity, so tests
     * or context refreshes never reuse a bean from a different context.
     */
    final class ListenerResolutionCache {
        private static final ClassValue<Optional<Type>> TARGET_PARAM_TYPES = new ClassValue<>() {
            @Override
            protected Optional<Type> computeValue(Class<?> type) {
                if (!GXMybatisListenerService.class.isAssignableFrom(type)) {
                    return Optional.empty();
                }
                Type target = TypeUtil.getTypeArgument(type, 0);
                if (target instanceof Class<?> || target instanceof ParameterizedType) {
                    return Optional.of(target);
                }
                // Raw types and unresolved TypeVariable/WildcardType payloads keep the raw source.
                return Optional.empty();
            }
        };
        private static final ClassValue<ListenerBeanHolder> LISTENER_BEANS = new ClassValue<>() {
            @Override
            protected ListenerBeanHolder computeValue(Class<?> type) {
                return new ListenerBeanHolder();
            }
        };

        private ListenerResolutionCache() {
        }

        private static @Nullable Type targetParamType(Class<? extends GXMybatisListenerService<?>> listenerClazz) {
            return TARGET_PARAM_TYPES.get(listenerClazz).orElse(null);
        }

        private static GXMybatisListenerService<Object> resolveListenerBean(
                Class<? extends GXMybatisListenerService<?>> listenerClazz) {
            @Nullable ApplicationContext context = GXSpringContextUtils.getApplicationContext();
            ListenerBeanHolder holder = LISTENER_BEANS.get(listenerClazz);
            if (context != null) {
                GXMybatisListenerService<Object> cached = holder.get(context);
                if (cached != null) {
                    return cached;
                }
            }
            GXMybatisListenerService<Object> resolved = lookupListenerBean(listenerClazz);
            if (context != null) {
                holder.put(context, resolved);
            }
            return resolved;
        }

        private static GXMybatisListenerService<Object> lookupListenerBean(
                Class<? extends GXMybatisListenerService<?>> listenerClazz) {
            String listenerBeanName = Introspector.decapitalize(listenerClazz.getSimpleName());
            GXMybatisListenerService<Object> resolved = asListener(
                    GXSpringContextUtils.getBean(listenerBeanName, listenerClazz));
            if (resolved == null) {
                String lowerFirstBeanName = CharSequenceUtil.lowerFirst(listenerClazz.getSimpleName());
                if (!lowerFirstBeanName.equals(listenerBeanName)) {
                    resolved = asListener(GXSpringContextUtils.getBean(lowerFirstBeanName, listenerClazz));
                }
            }
            boolean namedWrongType = false;
            if (resolved == null) {
                Object namedBean = GXSpringContextUtils.getBean(listenerBeanName);
                resolved = asListener(namedBean);
                namedWrongType = namedBean != null && resolved == null;
            }
            if (resolved == null) {
                resolved = asListener(GXSpringContextUtils.getBean(listenerClazz));
            }
            if (resolved == null) {
                if (namedWrongType) {
                    throw new GXBusinessException("MyBatis listener bean type mismatch: " + listenerClazz.getName());
                }
                throw new GXBusinessException("MyBatis listener bean not found: " + listenerClazz.getName());
            }
            return resolved;
        }

        private static @Nullable GXMybatisListenerService<Object> asListener(@Nullable Object bean) {
            if (bean instanceof GXMybatisListenerService<?> listener) {
                return (GXMybatisListenerService<Object>) listener;
            }
            return null;
        }

        private static final class ListenerBeanHolder {
            private volatile @Nullable ApplicationContext context;
            private volatile @Nullable GXMybatisListenerService<Object> bean;

            private @Nullable GXMybatisListenerService<Object> get(ApplicationContext currentContext) {
                return context == currentContext ? bean : null;
            }

            private void put(ApplicationContext currentContext, GXMybatisListenerService<Object> resolved) {
                context = currentContext;
                bean = resolved;
            }
        }
    }
}

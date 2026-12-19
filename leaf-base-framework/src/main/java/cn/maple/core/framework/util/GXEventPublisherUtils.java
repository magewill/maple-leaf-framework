package cn.maple.core.framework.util;

import cn.maple.core.framework.event.GXBaseEvent;
import cn.maple.core.framework.event.center.AsyncEventBusCenter;
import cn.maple.core.framework.event.center.SyncEventBusCenter;
import cn.maple.core.framework.exception.GXBusinessException;
import com.google.common.collect.MapMaker;
import com.google.common.eventbus.AsyncEventBus;
import com.google.common.eventbus.EventBus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationContext;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Objects;
import java.util.concurrent.ConcurrentMap;

public class GXEventPublisherUtils {
    private static final int REGISTER_LOCK_STRIPE_SIZE = 64;
    private static final int EVENT_METADATA_LOG_MAX_LENGTH = 128;
    private static final Logger LOG = LoggerFactory.getLogger(GXEventPublisherUtils.class);
    /**
     * 按事件总线与监听器身份记录注册状态：弱键避免长期持有总线/监听器，身份比较避免哈希碰撞误判。
     */
    private static final ConcurrentMap<EventBus, ConcurrentMap<Object, Boolean>> EVENT_BUS_REGISTER_CACHE =
            new MapMaker().weakKeys().makeMap();
    private static final Object[] EVENT_BUS_REGISTER_LOCK_STRIPES = initRegisterLockStripes();

    private GXEventPublisherUtils() {
    }

    public static <T> void publishEvent(GXBaseEvent<T> event) {
        if (event == null) {
            throw new IllegalArgumentException("Event must not be null");
        }
        ApplicationContext applicationContext = GXSpringContextUtils.getApplicationContext();
        if (applicationContext == null) {
            throw new GXBusinessException("ApplicationContext is unavailable");
        }
        applicationContext.publishEvent(event);
    }

    /**
     * Publishes an event after a successfully committed transaction, or immediately when no actual transaction exists.
     * <p>
     * A publishing failure after transaction completion is logged and contained because the database transaction has
     * already committed at that point. Without a transaction, publishing remains immediate and preserves the
     * caller-visible exception behavior.
     * <p>
     * This method is not a durable outbox: a process failure between commit and callback can still lose the event.
     * Synchronous listeners that write to the database should use a new transaction propagation.
     */
    public static <T> void publishEventAfterCommit(GXBaseEvent<T> event) {
        if (event == null) {
            throw new IllegalArgumentException("Event must not be null");
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()
                && TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status != TransactionSynchronization.STATUS_COMMITTED) {
                        return;
                    }
                    try {
                        publishEvent(event);
                    } catch (RuntimeException exception) {
                        logAfterCommitPublishFailure(event, exception);
                    }
                }
            });
            return;
        }
        publishEvent(event);
    }

    public static <T> void publishGuavaAsyncEvent(GXBaseEvent<T> event, Class<?> listenerClazz) {
        AsyncEventBus asyncEventBus = getAsyncEventBus();
        Object listener = GXSpringContextUtils.getBean(listenerClazz);
        if (Objects.isNull(listener)) {
            throw new GXBusinessException("Event listener bean does not exist");
        }
        registerAndPostEvent(asyncEventBus, listener, event);
    }

    public static <T> void publishGuavaSyncEvent(GXBaseEvent<T> event, Class<?> listenerClazz) {
        EventBus eventBus = getSyncEventBus();
        Object listener = GXSpringContextUtils.getBean(listenerClazz);
        if (Objects.isNull(listener)) {
            throw new GXBusinessException("Event listener bean does not exist");
        }
        registerAndPostEvent(eventBus, listener, event);
    }

    public static <T> void publishGuavaAsyncEvent(GXBaseEvent<T> event, Object listener) {
        registerAndPostEvent(getAsyncEventBus(), listener, event);
    }

    public static <T> void publishGuavaSyncEvent(GXBaseEvent<T> event, Object listener) {
        registerAndPostEvent(getSyncEventBus(), listener, event);
    }

    public static void unregisterGuavaAsyncEventObserver(Object listener) {
        if (listener == null) {
            throw new IllegalArgumentException("Event listener must not be null");
        }
        unregisterEventObserver(getAsyncEventBus(), listener);
    }

    public static void unregisterGuavaSyncEventObserver(Object listener) {
        if (listener == null) {
            throw new IllegalArgumentException("Event listener must not be null");
        }
        unregisterEventObserver(getSyncEventBus(), listener);
    }

    public static void unregisterGuavaAsyncEventObserver(Class<?> listenerClazz) {
        if (listenerClazz == null) {
            throw new IllegalArgumentException("Event listener class must not be null");
        }
        Object listener = GXSpringContextUtils.getBean(listenerClazz);
        if (Objects.isNull(listener)) {
            return;
        }
        unregisterEventObserver(getAsyncEventBus(), listener);
    }

    public static void unregisterGuavaSyncEventObserver(Class<?> listenerClazz) {
        if (listenerClazz == null) {
            throw new IllegalArgumentException("Event listener class must not be null");
        }
        Object listener = GXSpringContextUtils.getBean(listenerClazz);
        if (Objects.isNull(listener)) {
            return;
        }
        unregisterEventObserver(getSyncEventBus(), listener);
    }

    private static EventBus getSyncEventBus() {
        EventBus eventBus = GXSpringContextUtils.getBean("eventBus", EventBus.class);
        return eventBus == null ? SyncEventBusCenter.getInstance() : eventBus;
    }

    private static AsyncEventBus getAsyncEventBus() {
        AsyncEventBus asyncEventBus = GXSpringContextUtils.getBean("asyncEventBus", AsyncEventBus.class);
        return asyncEventBus == null ? AsyncEventBusCenter.getInstance() : asyncEventBus;
    }

    private static <T> void registerAndPostEvent(EventBus eventBus, Object listener, GXBaseEvent<T> event) {
        if (event == null) {
            throw new IllegalArgumentException("Event must not be null");
        }
        if (listener == null) {
            throw new GXBusinessException("Event listener does not exist");
        }
        ConcurrentMap<Object, Boolean> registeredListeners = registeredListeners(eventBus);
        if (Boolean.TRUE.equals(registeredListeners.get(listener))) {
            eventBus.post(event);
            return;
        }
        synchronized (resolveRegisterLock(eventBus, listener)) {
            if (!Boolean.TRUE.equals(registeredListeners.get(listener))) {
                eventBus.register(listener);
                registeredListeners.put(listener, Boolean.TRUE);
            }
        }
        eventBus.post(event);
    }

    private static void unregisterEventObserver(EventBus eventBus, Object listener) {
        if (listener == null) {
            return;
        }
        ConcurrentMap<Object, Boolean> registeredListeners = registeredListeners(eventBus);
        synchronized (resolveRegisterLock(eventBus, listener)) {
            try {
                eventBus.unregister(listener);
            } catch (IllegalArgumentException exception) {
                // Guava 对未注册监听器抛出 "missing event subscriber ..."；仅在该幂等场景忽略，注解配置错误继续抛出
                final String message = exception.getMessage();
                if (message == null || !message.startsWith("missing event subscriber")) {
                    throw exception;
                }
            } finally {
                registeredListeners.remove(listener);
            }
        }
    }

    private static ConcurrentMap<Object, Boolean> registeredListeners(EventBus eventBus) {
        ConcurrentMap<Object, Boolean> listenerCache = EVENT_BUS_REGISTER_CACHE.get(eventBus);
        if (listenerCache == null) {
            ConcurrentMap<Object, Boolean> created = new MapMaker().weakKeys().makeMap();
            listenerCache = EVENT_BUS_REGISTER_CACHE.putIfAbsent(eventBus, created);
            if (listenerCache == null) {
                listenerCache = created;
            }
        }
        return listenerCache;
    }

    private static Object[] initRegisterLockStripes() {
        Object[] stripes = new Object[REGISTER_LOCK_STRIPE_SIZE];
        for (int i = 0; i < stripes.length; i++) {
            stripes[i] = new Object();
        }
        return stripes;
    }

    private static Object resolveRegisterLock(EventBus eventBus, Object listener) {
        final int identityHash = System.identityHashCode(eventBus) * 31 + System.identityHashCode(listener);
        final int lockIndex = (identityHash & Integer.MAX_VALUE) % REGISTER_LOCK_STRIPE_SIZE;
        return EVENT_BUS_REGISTER_LOCK_STRIPES[lockIndex];
    }

    private static void logAfterCommitPublishFailure(GXBaseEvent<?> event, RuntimeException exception) {
        LOG.error(
                "Failed to publish event after transaction commit: eventClass={}, eventType={}, eventName={}",
                event == null ? null : event.getClass().getName(),
                event == null ? null : sanitizeEventMetadata(event.getEventType()),
                event == null || event.getEventName() == null ? null : sanitizeEventMetadata(event.getEventName().toString()),
                exception
        );
    }

    private static String sanitizeEventMetadata(String value) {
        if (value == null) {
            return null;
        }
        final StringBuilder sanitized = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            final char current = value.charAt(i);
            if (Character.isISOControl(current) || current == '\u2028' || current == '\u2029') {
                sanitized.append(' ');
            } else {
                sanitized.append(current);
            }
        }
        if (sanitized.length() <= EVENT_METADATA_LOG_MAX_LENGTH) {
            return sanitized.toString();
        }
        return sanitized.substring(0, EVENT_METADATA_LOG_MAX_LENGTH) + "...";
    }
}

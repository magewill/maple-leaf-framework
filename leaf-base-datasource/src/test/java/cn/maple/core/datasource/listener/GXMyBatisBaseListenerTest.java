package cn.maple.core.datasource.listener;

import cn.hutool.core.lang.Dict;
import cn.maple.core.datasource.constant.GXMyBatisEventConstant;
import cn.maple.core.datasource.enums.GXModelEventNamingEnums;
import cn.maple.core.datasource.event.GXMyBatisModelSaveEntityEvent;
import cn.maple.core.datasource.event.GXMyBatisModelUpdateEntityEvent;
import cn.maple.core.datasource.service.GXMybatisListenerService;
import cn.maple.core.datasource.aspect.mybatis.support.GXMyBatisListenerMetrics;
import cn.maple.core.datasource.aspect.mybatis.support.GXMyBatisListenerTaskContext;
import cn.maple.core.datasource.config.GXLogCapture;
import cn.maple.core.framework.util.GXSpringContextUtils;
import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.springframework.context.ApplicationContext;
import org.springframework.context.event.EventListener;

import java.util.Arrays;
import java.util.Collections;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;

class GXMyBatisBaseListenerTest {
    @Test
    void virtualMachineErrorIsRethrownBeforeCountingOrLogging() {
        VirtualMachineErrorListener listener = new VirtualMachineErrorListener();
        GXMyBatisModelSaveEntityEvent<Dict> event = saveEvent(
                Dict.create().set("id", 1), VirtualMachineErrorListener.class, false, false, false);
        long failedBefore = GXMyBatisListenerMetrics.snapshot().failed();
        GXLogCapture capture = GXLogCapture.attach(GXMyBatisBaseListener.class);
        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class)) {
            stubListenerBean(springContext, listener);
            assertThrows(OutOfMemoryError.class,
                    () -> new GXMyBatisSyncListener().listenerSaveEntity(event));
        } finally {
            capture.detach();
        }

        assertEquals(failedBefore, GXMyBatisListenerMetrics.snapshot().failed(),
                "A VirtualMachineError must not be counted as a regular callback failure");
        assertEquals(0, capture.count(Level.ERROR),
                "A VirtualMachineError must be rethrown before allocating log messages");
        assertEquals(0, GXMyBatisListenerTaskContext.currentDeliveryDepth());
    }

    @Test
    void wrongTypeNamedBeanDoesNotBlockTypeLookupFallback() {
        NamedConflictListener listener = new NamedConflictListener();
        GXMyBatisModelSaveEntityEvent<Dict> event = saveEvent(
                Dict.create().set("id", 1), NamedConflictListener.class, false, false, false);

        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class)) {
            springContext.when(() -> GXSpringContextUtils.getBean(anyString(), Mockito.any(Class.class)))
                    .thenReturn(null);
            springContext.when(() -> GXSpringContextUtils.getBean(anyString()))
                    .thenReturn("wrong-type-bean");
            springContext.when(() -> GXSpringContextUtils.getBean(NamedConflictListener.class))
                    .thenReturn(listener);

            assertDoesNotThrow(() -> new GXMyBatisSyncListener().listenerSaveEntity(event));
        }

        assertEquals(1, listener.calls.get());
    }

    @Test
    void unresolvedGenericListenerReceivesRawPayload() {
        GenericListener<Object> bean = new GenericListener<>();
        GXMyBatisModelSaveEntityEvent<Dict> event = saveEvent(
                Dict.create().set("username", "alice"), GenericListener.class, false, false, false);

        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class)) {
            stubListenerBean(springContext, bean);
            new GXMyBatisSyncListener().listenerSaveEntity(event);
        }

        assertSame(event.getSource(), bean.received,
                "An unresolved TypeVariable must pass the raw payload through unchanged");
    }

    @Test
    void wrapperOnlyUpdateDeliversNullToTypedEntityListenerAndEmptyDictToMapListener() {
        Dict payload = Dict.create()
                .set(GXMyBatisEventConstant.OPERATION, "update")
                .set(GXMyBatisEventConstant.ENTITY_DATA, Dict.create())
                .set(GXMyBatisEventConstant.KEY_VALUE_PAIRS, Dict.create().set("id", 7))
                .set(GXMyBatisEventConstant.KEY_OPERATOR_PAIRS, Dict.create().set("id", "="))
                .set(GXMyBatisEventConstant.RAW_WHERE_SQL, "id = ?");
        TypedEntityListener entityListener = new TypedEntityListener();
        EmptyDictListener dictListener = new EmptyDictListener();

        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class)) {
            springContext.when(() -> GXSpringContextUtils.getBean(anyString(), Mockito.any(Class.class)))
                    .thenAnswer(invocation -> {
                        Class<?> required = invocation.getArgument(1);
                        return required == TypedEntityListener.class ? entityListener : dictListener;
                    });
            new GXMyBatisSyncListener().listenerUpdateEntity(updateEvent(payload, TypedEntityListener.class));
            new GXMyBatisSyncListener().listenerUpdateEntity(updateEvent(payload, EmptyDictListener.class));
        }

        assertEquals(1, entityListener.calls.get());
        assertNull(entityListener.received, "A typed entity listener has no entity for a wrapper-only update");
        assertEquals(1, dictListener.calls.get());
        assertTrue(dictListener.received.isEmpty(), "A map-shaped listener keeps the empty payload map");
    }

    @Test
    void deferredSyncFailureLogUsesSyncAfterCommitModeAndStaysIsolated() {
        FailingListener listener = new FailingListener();
        GXMyBatisModelSaveEntityEvent<Dict> event = saveEvent(
                Dict.create().set("id", 1), FailingListener.class, false, true, true);
        long failedBefore = GXMyBatisListenerMetrics.snapshot().failed();
        GXLogCapture capture = GXLogCapture.attach(GXMyBatisBaseListener.class);
        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class)) {
            stubListenerBean(springContext, listener);
            assertDoesNotThrow(() -> new GXMyBatisSyncListener().listenerSaveEntity(event));
        } finally {
            capture.detach();
        }

        assertTrue(capture.hasEvent(Level.ERROR, "mode=sync-after-commit"));
        assertEquals(failedBefore + 1L, GXMyBatisListenerMetrics.snapshot().failed());
        assertNull(event.getParam().get(GXMyBatisEventConstant.PENDING_CALLBACK_FAILURE));
    }

    @Test
    void everyModelEventTypeHasOneSyncAndOneAsyncListenerEntryPoint() {
        Set<String> syncConditions = conditionsOf(GXMyBatisSyncListener.class);
        Set<String> asyncConditions = conditionsOf(GXMyBatisAsyncListener.class);

        assertEquals(8, syncConditions.size());
        assertEquals(8, asyncConditions.size());
        for (GXModelEventNamingEnums naming : GXModelEventNamingEnums.values()) {
            Set<String> conditions = naming.name().startsWith("SYNC_") ? syncConditions : asyncConditions;
            String expectedFragment = "." + naming.name() + ".getEventType()";
            assertTrue(conditions.stream().anyMatch(condition -> condition.contains(expectedFragment)),
                    () -> "Missing listener condition for " + naming.name());
        }
        assertFalse(GXMyBatisSyncListener.class.isAnnotationPresent(
                org.springframework.boot.autoconfigure.condition.ConditionalOnProperty.class));
        assertFalse(GXMyBatisAsyncListener.class.isAnnotationPresent(
                org.springframework.boot.autoconfigure.condition.ConditionalOnProperty.class));
    }

    @Test
    void listenerBeanIsCachedPerListenerClassWithinSameApplicationContext() {
        CachedBeanListener listener = new CachedBeanListener();
        ApplicationContext context = Mockito.mock(ApplicationContext.class);
        GXMyBatisSyncListener syncListener = new GXMyBatisSyncListener();

        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class)) {
            springContext.when(GXSpringContextUtils::getApplicationContext).thenReturn(context);
            springContext.when(() -> GXSpringContextUtils.getBean(anyString(), eq(CachedBeanListener.class)))
                    .thenReturn(listener);

            syncListener.listenerSaveEntity(saveEvent(
                    Dict.create().set("id", 1), CachedBeanListener.class, false, false, false));
            syncListener.listenerSaveEntity(saveEvent(
                    Dict.create().set("id", 2), CachedBeanListener.class, false, false, false));

            springContext.verify(() -> GXSpringContextUtils.getBean(anyString(), eq(CachedBeanListener.class)),
                    Mockito.times(1));
        }

        assertEquals(2, listener.calls.get());
    }

    private static Set<String> conditionsOf(Class<?> listenerClass) {
        Set<String> conditions = Arrays.stream(listenerClass.getDeclaredMethods())
                .map(method -> method.getAnnotation(EventListener.class))
                .filter(Objects::nonNull)
                .map(EventListener::condition)
                .filter(condition -> !condition.isBlank())
                .collect(Collectors.toSet());
        if (conditions.isEmpty()) {
            return Collections.emptySet();
        }
        return conditions;
    }

    private static GXMyBatisModelSaveEntityEvent<Dict> saveEvent(Dict source, Class<?> listenerClass,
                                                               boolean async, boolean deferred, boolean propagate) {
        Dict param = listenerParam(listenerClass, async, deferred, propagate);
        return new GXMyBatisModelSaveEntityEvent<>(source,
                GXModelEventNamingEnums.SYNC_SAVE_ENTITY.getEventType(), param,
                GXModelEventNamingEnums.SYNC_SAVE_ENTITY.getEventName());
    }

    private static GXMyBatisModelUpdateEntityEvent<Dict> updateEvent(Dict source, Class<?> listenerClass) {
        Dict param = listenerParam(listenerClass, false, false, false);
        return new GXMyBatisModelUpdateEntityEvent<>(source,
                GXModelEventNamingEnums.SYNC_UPDATE_ENTITY.getEventType(), param,
                GXModelEventNamingEnums.SYNC_UPDATE_ENTITY.getEventName());
    }

    private static Dict listenerParam(Class<?> listenerClass, boolean async, boolean deferred, boolean propagate) {
        return Dict.create()
                .set(GXMyBatisEventConstant.LISTENER_CLAZZ, listenerClass)
                .set(GXMyBatisEventConstant.LISTENER_CLAZZ_NAME, listenerClass.getSimpleName())
                .set(GXMyBatisEventConstant.PROPAGATE_EXCEPTION, propagate)
                .set(GXMyBatisEventConstant.ASYNC_DELIVERY, async)
                .set(GXMyBatisEventConstant.DEFERRED_DELIVERY, deferred)
                .set(GXMyBatisEventConstant.OPERATION_ID, "test#1");
    }

    private static void stubListenerBean(MockedStatic<GXSpringContextUtils> springContext, Object listener) {
        springContext.when(() -> GXSpringContextUtils.getBean(anyString(), Mockito.any(Class.class)))
                .thenReturn(listener);
    }

    private static class VirtualMachineErrorListener implements GXMybatisListenerService<Object> {
        @Override
        public void saveEntityListener(Object data) {
            throw new OutOfMemoryError("simulated vm error");
        }
    }

    private static class NamedConflictListener implements GXMybatisListenerService<Object> {
        private final AtomicInteger calls = new AtomicInteger();

        @Override
        public void saveEntityListener(Object data) {
            calls.incrementAndGet();
        }
    }

    private static class GenericListener<T> implements GXMybatisListenerService<T> {
        private Object received;

        @Override
        public void saveEntityListener(T data) {
            this.received = data;
        }
    }

    private static class ImmutableEntity {
        private final int id;

        private ImmutableEntity(int id) {
            this.id = id;
        }

        public int getId() {
            return id;
        }
    }

    private static class TypedEntityListener implements GXMybatisListenerService<ImmutableEntity> {
        private final AtomicInteger calls = new AtomicInteger();
        private ImmutableEntity received;

        @Override
        public void updateEntityListener(ImmutableEntity data, Dict keyValuePairs, Dict keyOperatorPairs) {
            calls.incrementAndGet();
            this.received = data;
        }
    }

    private static class EmptyDictListener implements GXMybatisListenerService<Dict> {
        private final AtomicInteger calls = new AtomicInteger();
        private Dict received = Dict.create();

        @Override
        public void updateEntityListener(Dict data, Dict keyValuePairs, Dict keyOperatorPairs) {
            calls.incrementAndGet();
            this.received = data;
        }
    }

    private static class FailingListener implements GXMybatisListenerService<Object> {
        @Override
        public void saveEntityListener(Object data) {
            throw new IllegalStateException("listener boom");
        }
    }

    private static class CachedBeanListener implements GXMybatisListenerService<Object> {
        private final AtomicInteger calls = new AtomicInteger();

        @Override
        public void saveEntityListener(Object data) {
            calls.incrementAndGet();
        }
    }
}

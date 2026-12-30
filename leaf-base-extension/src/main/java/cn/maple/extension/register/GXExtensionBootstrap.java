package cn.maple.extension.register;

import cn.hutool.http.HttpStatus;
import cn.maple.extension.GXExtension;
import cn.maple.extension.GXExtensionPoint;
import cn.maple.extension.GXExtensions;
import cn.maple.extension.exception.GXExtensionException;
import jakarta.annotation.Resource;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Registers Spring beans annotated with {@link GXExtension} or {@link GXExtensions} at startup.
 * <p>
 * Both annotation types are collected into a single bean name set, so a bean mixing a single
 * annotation with a container is registered exactly once, with all of its declared coordinates.
 */
@Component
public class GXExtensionBootstrap implements SmartInitializingSingleton {
    @SuppressWarnings("NullAway.Init")
    @Resource
    private GXExtensionRegister extensionRegister;

    @SuppressWarnings("NullAway.Init")
    @Resource
    private ApplicationContext applicationContext;

    private final Object initLock = new Object();

    private boolean initialized;

    @Override
    public void afterSingletonsInstantiated() {
        init();
    }

    /**
     * Scans the Spring context and registers extension point beans once.
     * <p>
     * Repeated or concurrent invocations are idempotent: only the first invocation registers
     * beans, and all annotated beans are validated before any registration is attempted.
     */
    public void init() {
        synchronized (initLock) {
            if (initialized) {
                return;
            }
            if (applicationContext == null || extensionRegister == null) {
                throw new IllegalStateException("Extension bootstrap dependencies are not initialized yet");
            }

            Set<String> beanNames = new TreeSet<>();
            beanNames.addAll(Set.of(applicationContext.getBeanNamesForAnnotation(GXExtension.class)));
            beanNames.addAll(Set.of(applicationContext.getBeanNamesForAnnotation(GXExtensions.class)));

            List<GXExtensionPoint> extensionPoints = new ArrayList<>(beanNames.size());
            for (String beanName : beanNames) {
                Object extension = applicationContext.getBean(beanName);
                if (extension instanceof GXExtensionPoint extensionPoint) {
                    extensionPoints.add(extensionPoint);
                } else {
                    throw new GXExtensionException("Bean annotated with GXExtension/GXExtensions must implement "
                            + "GXExtensionPoint interface: bean=" + GXExtensionRegister.asciiSafe(beanName)
                            + ", class=" + GXExtensionRegister.asciiSafe(extension.getClass().getName())
                            + ", candidates=[]", HttpStatus.HTTP_INTERNAL_ERROR);
                }
            }
            for (GXExtensionPoint extensionPoint : extensionPoints) {
                extensionRegister.doRegistration(extensionPoint);
            }
            initialized = true;
        }
    }
}

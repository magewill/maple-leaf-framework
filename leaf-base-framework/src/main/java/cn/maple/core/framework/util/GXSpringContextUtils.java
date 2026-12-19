package cn.maple.core.framework.util;

import cn.maple.core.framework.config.aware.GXApplicationContextSingleton;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.beans.factory.NoUniqueBeanDefinitionException;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.Environment;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

public class GXSpringContextUtils {
    private static final Logger LOG = LoggerFactory.getLogger(GXSpringContextUtils.class);

    private GXSpringContextUtils() {
    }

    public static ApplicationContext getApplicationContext() {
        return GXApplicationContextSingleton.INSTANCE.getApplicationContext();
    }

    public static Object getBean(String name) {
        ApplicationContext applicationContext = getApplicationContext();
        if (Objects.isNull(name) || Objects.isNull(applicationContext)) {
            return null;
        }
        try {
            return applicationContext.getBean(name);
        } catch (NoSuchBeanDefinitionException e) {
            LOG.debug("Bean not found: name={}", name);
        } catch (BeanCreationException e) {
            LOG.error("Failed to create bean: name={}, error={}", name, e.getMessage(), e);
        } catch (BeansException e) {
            LOG.warn("Failed to get bean: name={}, error={}", name, e.getMessage());
        } catch (Exception e) {
            LOG.debug("Failed to get bean: name={}, type={}, error={}", name, e.getClass().getName(), e.getMessage());
        }
        return null;
    }

    public static <T> T getBean(Class<T> clazz) {
        ApplicationContext applicationContext = getApplicationContext();
        if (Objects.isNull(clazz) || Objects.isNull(applicationContext)) {
            return null;
        }
        try {
            return applicationContext.getBean(clazz);
        } catch (NoUniqueBeanDefinitionException e) {
            LOG.warn("Multiple beans found for type={}, count={}", clazz.getName(), e.getNumberOfBeansFound());
        } catch (NoSuchBeanDefinitionException e) {
            LOG.debug("Bean not found: type={}", clazz.getName());
        } catch (BeanCreationException e) {
            LOG.error("Failed to create bean: type={}, error={}", clazz.getName(), e.getMessage(), e);
        } catch (BeansException e) {
            LOG.debug("Failed to get bean: type={}, error={}", clazz.getSimpleName(), e.getMessage());
        } catch (Exception e) {
            LOG.debug("Failed to get bean: type={}, errorType={}, error={}", clazz.getSimpleName(), e.getClass().getName(), e.getMessage());
        }
        return null;
    }

    public static <T> T getBean(String name, Class<T> requiredType) {
        ApplicationContext applicationContext = getApplicationContext();
        if (Objects.isNull(name) || Objects.isNull(requiredType) || Objects.isNull(applicationContext)) {
            return null;
        }
        try {
            return applicationContext.getBean(name, requiredType);
        } catch (NoSuchBeanDefinitionException e) {
            LOG.debug("Bean not found: name={}, type={}", name, requiredType.getName());
        } catch (BeanCreationException e) {
            LOG.error("Failed to create bean: name={}, type={}, error={}", name, requiredType.getName(), e.getMessage(), e);
        } catch (BeansException e) {
            LOG.debug("Failed to get bean: name={}, type={}, error={}", name, requiredType.getSimpleName(), e.getMessage());
        } catch (Exception e) {
            LOG.debug("Failed to get bean: name={}, type={}, errorType={}, error={}",
                    name, requiredType.getSimpleName(), e.getClass().getName(), e.getMessage());
        }
        return null;
    }

    public static boolean containsBean(String name) {
        ApplicationContext applicationContext = getApplicationContext();
        if (Objects.isNull(name) || Objects.isNull(applicationContext)) {
            return false;
        }
        try {
            return applicationContext.containsBean(name);
        } catch (Exception e) {
            LOG.debug("Failed to check bean existence: name={}, error={}", name, e.getMessage());
            return false;
        }
    }

    public static boolean isSingleton(String name) {
        ApplicationContext applicationContext = getApplicationContext();
        if (Objects.isNull(name) || Objects.isNull(applicationContext) || !containsBean(name)) {
            return false;
        }
        try {
            return applicationContext.isSingleton(name);
        } catch (Exception e) {
            LOG.debug("Failed to check singleton bean: name={}, error={}", name, e.getMessage());
            return false;
        }
    }

    public static Class<?> getType(String name) {
        ApplicationContext applicationContext = getApplicationContext();
        if (Objects.isNull(name) || Objects.isNull(applicationContext) || !containsBean(name)) {
            return null;
        }
        try {
            return applicationContext.getType(name);
        } catch (Exception e) {
            LOG.debug("Failed to get bean type: name={}, error={}", name, e.getMessage());
            return null;
        }
    }

    public static <T> Map<String, T> getBeans(Class<T> clazz) {
        ApplicationContext applicationContext = getApplicationContext();
        if (Objects.isNull(clazz) || Objects.isNull(applicationContext)) {
            return new LinkedHashMap<>();
        }
        try {
            return applicationContext.getBeansOfType(clazz);
        } catch (Exception e) {
            LOG.debug("Failed to get beans: type={}, error={}", clazz.getSimpleName(), e.getMessage());
            return new LinkedHashMap<>();
        }
    }

    public static Environment getEnvironment() {
        ApplicationContext applicationContext = getApplicationContext();
        if (Objects.isNull(applicationContext)) {
            return null;
        }
        try {
            return applicationContext.getEnvironment();
        } catch (Exception e) {
            LOG.debug("Failed to get environment: error={}", e.getMessage());
            return null;
        }
    }

    /**
     * 注册单例 Bean。
     *
     * <p>仅在当前 ApplicationContext 实现 {@link ConfigurableApplicationContext} 时生效；上下文缺失、
     * 类型不支持或注册失败时仅记录日志，不抛异常。</p>
     */
    public static void registerSingleton(String beanName, Object singletonObject) {
        ApplicationContext applicationContext = getApplicationContext();
        if (Objects.isNull(beanName) || beanName.trim().isEmpty()) {
            throw new IllegalArgumentException("Bean name must not be null or empty");
        }
        if (Objects.isNull(singletonObject)) {
            throw new IllegalArgumentException("Bean instance must not be null");
        }
        if (Objects.isNull(applicationContext)) {
            LOG.error("ApplicationContext is null, cannot register bean: {}", beanName);
            return;
        }

        try {
            if (applicationContext instanceof ConfigurableApplicationContext configurableApplicationContext) {
                ConfigurableListableBeanFactory beanFactory = configurableApplicationContext.getBeanFactory();
                synchronized (beanFactory) {
                    if (beanFactory.containsBean(beanName)) {
                        LOG.debug("Bean name already exists, skip register: name={}", beanName);
                        return;
                    }
                    beanFactory.registerSingleton(beanName, singletonObject);
                    LOG.debug("Registered singleton bean: name={}, type={}", beanName, singletonObject.getClass().getName());
                }
            } else {
                LOG.debug("Cannot register bean: ApplicationContext is not ConfigurableApplicationContext");
            }
        } catch (Exception e) {
            LOG.error("Failed to register singleton bean: name={}, type={}, error={}", beanName, singletonObject.getClass().getName(), e.getMessage(), e);
        }
    }
}

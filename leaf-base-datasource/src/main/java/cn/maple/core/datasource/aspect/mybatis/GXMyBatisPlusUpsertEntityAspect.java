package cn.maple.core.datasource.aspect.mybatis;

import cn.hutool.core.convert.Convert;
import cn.hutool.core.lang.Dict;
import cn.hutool.core.util.ObjectUtil;
import cn.maple.core.datasource.aspect.mybatis.support.GXMyBatisListenerAspectSupport;
import cn.maple.core.datasource.aspect.mybatis.support.GXMyBatisListenerEventPublisher;
import cn.maple.core.datasource.enums.GXModelEventNamingEnums;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.stereotype.Component;

/**
 * Intercepts the single-entity upsert {@code BaseMapper.insertOrUpdate(T)}.
 *
 * <p>{@code insertOrUpdate} is a default method that internally calls {@code insert} or
 * {@code updateById} on the same proxy. Those inner calls never re-enter the AOP proxy, so this
 * aspect observes the write exactly once while the existing insert/update aspects stay untouched.</p>
 *
 * <p>The returned value is a bare {@code boolean}: the framework cannot tell whether a row was
 * inserted or updated without an extra primary-key lookup, so the event type and payload never claim
 * either action. {@code IService.saveOrUpdate(T)} only delegates to {@code insertOrUpdate} and is
 * therefore covered by the same interception.</p>
 */
@Aspect
@Component
public class GXMyBatisPlusUpsertEntityAspect {
    private final GXMyBatisListenerEventPublisher eventPublisher;

    public GXMyBatisPlusUpsertEntityAspect(GXMyBatisListenerEventPublisher eventPublisher) {
        this.eventPublisher = eventPublisher;
    }

    @Around("""
            target(cn.maple.core.datasource.mapper.GXBaseMapper)
            && execution(* com.baomidou.mybatisplus.core.mapper.BaseMapper.insertOrUpdate(Object))
            """)
    public Object around(ProceedingJoinPoint point) throws Throwable {
        Object proceed = point.proceed();
        if (!GXMyBatisListenerAspectSupport.isSuccessfulResult(proceed)) {
            return proceed;
        }
        GXMyBatisListenerAspectSupport.publishIfDeclared(eventPublisher, point,
                GXModelEventNamingEnums.SYNC_UPSERT_ENTITY, GXModelEventNamingEnums.ASYNC_UPSERT_ENTITY,
                () -> handlePointArgs(point));
        return proceed;
    }

    /**
     * The payload is the entity snapshot itself, exactly like {@code sync_save_entity}: the method
     * returns only a boolean, so the delivery must not carry an action marker nor an
     * {@code operation} key (contracts/event-payload.md 事件类型).
     */
    private Dict handlePointArgs(ProceedingJoinPoint point) {
        Object[] args = point.getArgs();
        if (ObjectUtil.isEmpty(args) || ObjectUtil.isNull(args[0])) {
            return Dict.create();
        }
        return Convert.convert(Dict.class, args[0]);
    }
}
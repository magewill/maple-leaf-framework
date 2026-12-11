package cn.maple.core.datasource.listener;

import cn.hutool.core.lang.Dict;
import cn.maple.core.datasource.event.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "maple.framework.enable.mybatis-listener", havingValue = "true", matchIfMissing = true)
@Async(value = "myBatisEventAsyncTaskExecutor")
public class GXMyBatisAsyncListener implements GXMyBatisBaseListener {
    @EventListener(condition = "T(cn.maple.core.datasource.enums.GXModelEventNamingEnums).ASYNC_SAVE_ENTITY.getEventType().equals(#root.event.eventType)")
    public void listenerSaveEntity(GXMyBatisModelSaveEntityEvent<Dict> saveEntityEvent) {
        GXMyBatisBaseListener.super.listenerSaveEntity(saveEntityEvent);
    }

    @EventListener(condition = "T(cn.maple.core.datasource.enums.GXModelEventNamingEnums).ASYNC_UPDATE_ENTITY.getEventType().equals(#root.event.eventType)")
    public void listenerUpdateEntity(GXMyBatisModelUpdateEntityEvent<Dict> updateEntityEvent) {
        GXMyBatisBaseListener.super.listenerUpdateEntity(updateEntityEvent);
    }

    @EventListener(condition = "T(cn.maple.core.datasource.enums.GXModelEventNamingEnums).ASYNC_UPSERT_ENTITY.getEventType().equals(#root.event.eventType)")
    public void listenerUpsertEntity(GXMyBatisModelUpsertEntityEvent<Dict> upsertEntityEvent) {
        GXMyBatisBaseListener.super.listenerUpsertEntity(upsertEntityEvent);
    }

    @EventListener(condition = "T(cn.maple.core.datasource.enums.GXModelEventNamingEnums).ASYNC_UPDATE_FIELD.getEventType().equals(#root.event.eventType)")
    public void listenerUpdateField(GXMyBatisModelUpdateFieldEvent<Dict> updateFieldEvent) {
        GXMyBatisBaseListener.super.listenerUpdateField(updateFieldEvent);
    }

    @EventListener(condition = "T(cn.maple.core.datasource.enums.GXModelEventNamingEnums).ASYNC_DELETE_SOFT.getEventType().equals(#root.event.eventType)")
    public void listenerDeleteSoft(GXMyBatisModelDeleteSoftEvent<Dict> deleteSoftEvent) {
        GXMyBatisBaseListener.super.listenerDeleteSoft(deleteSoftEvent);
    }

    @EventListener(condition = "T(cn.maple.core.datasource.enums.GXModelEventNamingEnums).ASYNC_DELETE.getEventType().equals(#root.event.eventType)")
    public void listenerDelete(GXMyBatisModelDeleteEvent<Dict> deleteEvent) {
        GXMyBatisBaseListener.super.listenerDelete(deleteEvent);
    }

    @EventListener(condition = "T(cn.maple.core.datasource.enums.GXModelEventNamingEnums).ASYNC_SAVE_BATCH_ENTITY.getEventType().equals(#root.event.eventType)")
    public void listenerSaveBatch(GXMyBatisModelSaveBatchEntityEvent<Dict> saveBatchEntityEvent) {
        GXMyBatisBaseListener.super.listenerSaveBatch(saveBatchEntityEvent);
    }

    @EventListener(condition = "T(cn.maple.core.datasource.enums.GXModelEventNamingEnums).ASYNC_BATCH_CHANGE.getEventType().equals(#root.event.eventType)")
    public void listenerBatchChange(GXMyBatisModelSaveBatchEntityEvent<Dict> batchChangeEvent) {
        GXMyBatisBaseListener.super.listenerBatchChange(batchChangeEvent);
    }
}

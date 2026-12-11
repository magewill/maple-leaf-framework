package cn.maple.core.datasource.event;

import cn.hutool.core.lang.Dict;
import cn.maple.core.framework.event.GXBaseEvent;

/**
 * Event for a single-row upsert performed through {@code BaseMapper.insertOrUpdate(T)}.
 *
 * <p>Kept separate from {@link GXMyBatisModelSaveEntityEvent} and
 * {@link GXMyBatisModelUpdateEntityEvent} on purpose: {@code insertOrUpdate} returns only a
 * {@code boolean}, so the framework cannot tell whether a row was inserted or updated without an
 * extra primary-key lookup. Reusing the save or update event would therefore mislabel the action.</p>
 */
public class GXMyBatisModelUpsertEntityEvent<M extends Dict> extends GXBaseEvent<M> {
    public GXMyBatisModelUpsertEntityEvent(M source) {
        super(source);
    }

    public GXMyBatisModelUpsertEntityEvent(M source, String eventType) {
        super(source, eventType);
    }

    public GXMyBatisModelUpsertEntityEvent(M source, String eventType, Dict param) {
        super(source, eventType, param);
    }

    public GXMyBatisModelUpsertEntityEvent(M source, String eventType, Dict param, String eventName) {
        super(source, eventType, param, eventName);
    }
}
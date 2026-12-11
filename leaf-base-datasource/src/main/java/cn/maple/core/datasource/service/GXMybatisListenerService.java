package cn.maple.core.datasource.service;

import cn.hutool.core.lang.Dict;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public interface GXMybatisListenerService<T> {
    Logger LOG = LoggerFactory.getLogger(GXMybatisListenerService.class);

    default void saveEntityListener(T data) {
        LOG.info("请自定义实现saveEntityListener监听逻辑");
    }

    default void updateEntityListener(T data, Dict keyValuePairs, Dict keyOperatorPairs) {
        LOG.info("请自定义实现updateEntityListener监听逻辑");
    }

    /**
     * Retains the original condition SQL when its structured form cannot be losslessly represented.
     * Existing listeners overriding the three-argument callback continue to receive the same data.
     */
    default void updateEntityListener(T data, Dict keyValuePairs, Dict keyOperatorPairs, String rawWhereSql) {
        updateEntityListener(data, keyValuePairs, keyOperatorPairs);
    }

    default void updateFieldListener(Dict updateFieldData, Dict conditionFieldData) {
        LOG.info("请自定义实现updateFieldListener监听逻辑");
    }

    /**
     * Operator-aware variant of {@link #updateFieldListener(Dict, Dict)}. Existing implementations
     * that override the two-argument method keep working through this default delegation.
     */
    default void updateFieldListener(Dict updateFieldData, Dict conditionFieldData, Dict conditionOperators) {
        updateFieldListener(updateFieldData, conditionFieldData);
    }

    /**
     * Single-row upsert, triggered by {@code BaseMapper.insertOrUpdate(T)} (and therefore also by
     * {@code IService.saveOrUpdate(T)}, which only delegates to it).
     *
     * <p>The payload carries the entity snapshot only: {@code insertOrUpdate} returns a bare
     * {@code boolean}, so the framework cannot tell whether the row was inserted or updated without
     * an extra primary-key lookup, and it deliberately does not guess. Use
     * {@code GXMyBatisBaseService#updateOrCreate} when the exact action matters.</p>
     *
     * <p>The default implementation is intentionally empty and MUST NOT delegate to
     * {@link #saveEntityListener(Object)} or {@link #updateEntityListener(Object, Dict, Dict)}:
     * either target would claim an action that is not known. Listeners must override this method to
     * receive upsert events.</p>
     */
    default void upsertEntityListener(T data) {
    }

    default void deleteSoftListener(Dict data) {
        LOG.info("请自定义实现deleteSoftListener监听逻辑");
    }

    default void deleteListener(Dict data) {
        LOG.info("Physical delete listener invoked");
    }

    default void saveBatchListener(Dict data) {
        LOG.info("请自定义实现saveBatchListener监听逻辑");
    }

    default void batchChangeListener(Dict data) {
        saveBatchListener(data);
    }
}

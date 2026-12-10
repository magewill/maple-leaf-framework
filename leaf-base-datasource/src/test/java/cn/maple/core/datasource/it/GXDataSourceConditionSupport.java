package cn.maple.core.datasource.it;

import cn.hutool.core.lang.Dict;
import cn.maple.core.datasource.it.entity.ListenerUserEntity;
import cn.maple.core.datasource.it.mapper.ListenerUserMapper;
import cn.maple.core.datasource.util.GXDBCommonUtils;
import cn.maple.core.framework.dto.inner.GXBaseQueryParamInnerDto;
import cn.maple.core.framework.dto.inner.condition.GXCondition;
import cn.maple.core.framework.dto.inner.condition.GXConditionGE;
import cn.maple.core.framework.dto.inner.condition.GXConditionIn;
import cn.maple.core.framework.dto.inner.condition.GXConditionIsNULL;
import cn.maple.core.framework.dto.inner.condition.GXConditionLE;
import cn.maple.core.framework.dto.inner.condition.GXConditionLikeFull;
import cn.maple.core.framework.dto.inner.condition.GXConditionStrEQ;
import cn.maple.core.framework.dto.inner.condition.GXConditionStrIn;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Shared real-database checks for the structured condition subclasses. Subclasses only choose the
 * configuration source (local properties or Nacos), so the same SQL semantics are verified in both
 * modes.
 */
abstract class GXDataSourceConditionSupport {
    private static final String TABLE_NAME = "t_listener_user";

    @Autowired
    protected ListenerUserMapper userMapper;

    @Autowired
    protected JdbcTemplate jdbcTemplate;

    protected void verifyStructuredConditionsAgainstRealDatabase() {
        jdbcTemplate.update("DELETE FROM " + TABLE_NAME);
        insert("alice", 10, "active");
        insert("bob", 20, "inactive");
        insert("carol", 30, null);

        assertEquals(1, query(new GXConditionStrEQ(null, "username", "alice")).size());
        assertEquals(2, query(new GXConditionStrIn(null, "username", Set.of("alice", "bob"))).size());
        assertEquals(2, query(
                new GXConditionGE(null, "score", 20),
                new GXConditionLE(null, "score", 30)).size());
        assertEquals(1, query(new GXConditionLikeFull(null, "username", "ali")).size());
        assertEquals(3, query(new GXConditionIsNULL(null, "ext")).size());

        verifyUpdateWrapperBindsConditionValues();
    }

    /**
     * Exercises {@code assemblyUpdateWrapper} through the real mapper update path (the same wrapper
     * {@code GXMyBatisDao#updateOrCreate} builds): a string condition is bound as a parameter and an
     * {@code IN} condition expands to every element. The apostrophe-preserving assertion lives in the
     * unit test {@code GXDBCommonUtilsTest}, because the rows seeded here hold plain values.
     */
    private void verifyUpdateWrapperBindsConditionValues() {
        UpdateWrapper<ListenerUserEntity> updateWrapper =
                GXDBCommonUtils.assemblyUpdateWrapper(List.of(new GXConditionStrEQ(null, "status", "inactive")));
        ListenerUserEntity patch = new ListenerUserEntity();
        patch.setScore(99);
        assertEquals(1, userMapper.update(patch, updateWrapper));
        assertEquals(99, scoreOf("bob"));
        assertEquals(10, scoreOf("alice"));

        Set<Number> scores = new LinkedHashSet<>(List.of(10, 99));
        UpdateWrapper<ListenerUserEntity> inWrapper =
                GXDBCommonUtils.assemblyUpdateWrapper(List.of(new GXConditionIn(null, "score", scores)));
        ListenerUserEntity inPatch = new ListenerUserEntity();
        inPatch.setStatus("matched");
        assertEquals(2, userMapper.update(inPatch, inWrapper));
        assertEquals("matched", statusOf("alice"));
        assertEquals("matched", statusOf("bob"));
        assertEquals(30, scoreOf("carol"), "The IN condition must not touch the row that is out of range");
    }

    private int scoreOf(String username) {
        return jdbcTemplate.queryForObject(
                "SELECT score FROM " + TABLE_NAME + " WHERE username = ?", Integer.class, username);
    }

    private String statusOf(String username) {
        return jdbcTemplate.queryForObject(
                "SELECT status FROM " + TABLE_NAME + " WHERE username = ?", String.class, username);
    }

    private void insert(String username, int score, String status) {
        ListenerUserEntity entity = new ListenerUserEntity();
        entity.setUsername(username);
        entity.setScore(score);
        entity.setStatus(status);
        assertEquals(1, userMapper.insert(entity));
    }

    private List<Dict> query(GXCondition<?>... conditions) {
        GXBaseQueryParamInnerDto queryParam = GXBaseQueryParamInnerDto.builder()
                .tableName(TABLE_NAME)
                .condition(List.of(conditions))
                .build();
        return userMapper.findByCondition(queryParam);
    }
}

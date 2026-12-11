package cn.maple.rocketmq.dto.inner;

import cn.hutool.core.lang.Dict;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;

class GXCdcEventTest {
    @Test
    void exposesNoSettersWhenEventIsBuilt() {
        for (Method method : GXCdcEvent.class.getMethods()) {
            assertThat(method.getName()).as("setter found: %s", method.getName()).doesNotStartWith("set");
        }
    }

    @Test
    void rejectsMapMutatorsWhenPayloadIsReadOnly() {
        GXCdcEvent event = event(Dict.create().set("id", 1));

        assertThatThrownBy(() -> event.getAfter().set("id", 999)).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> event.getAfter().setIgnoreNull("id", 999))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> event.getAfter().put("id", 999)).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> event.getAfter().putAll(Map.of("id", 999)))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> event.getAfter().remove("id")).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> event.getAfter().clear()).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> event.getAfter().replace("id", 999)).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> event.getAfter().replace("id", 1, 999))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> event.getAfter().putIfAbsent("id", 999))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> event.getAfter().compute("id", (key, value) -> 999))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> event.getAfter().computeIfPresent("id", (key, value) -> 999))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> event.getAfter().computeIfAbsent("id", key -> 999))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> event.getAfter().merge("id", 999, (oldValue, newValue) -> newValue))
                .isInstanceOf(UnsupportedOperationException.class);

        assertThat(event.getAfter().getInt("id")).isEqualTo(1);
    }

    @Test
    void rejectsSequencedMapMutatorsWhenPayloadIsReadOnly() {
        GXCdcEvent event = event(Dict.create().set("id", 1).set("name", "a"));

        assertThatThrownBy(() -> event.getAfter().replaceAll((key, value) -> "mutated"))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> event.getAfter().putFirst("first", 1))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> event.getAfter().putLast("last", 1))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> event.getAfter().pollFirstEntry()).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> event.getAfter().pollLastEntry()).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> event.getAfter().reversed().put("reversed", 1))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> event.getAfter().reversed().entrySet().removeIf(entry -> true))
                .isInstanceOf(UnsupportedOperationException.class);

        assertThat(event.getAfter()).containsOnly(entry("id", 1), entry("name", "a"));
    }

    @Test
    void rejectsViewMutationsWhenPayloadIsReadOnly() {
        GXCdcEvent event = event(Dict.create().set("id", 1).set("name", "a"));

        assertThatThrownBy(() -> event.getAfter().entrySet().iterator().next().setValue(999))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> event.getAfter().entrySet().remove(null))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> event.getAfter().sequencedEntrySet().removeFirst())
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> event.getAfter().sequencedEntrySet().getFirst().setValue(999))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> event.getAfter().keySet().remove("id"))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> event.getAfter().sequencedKeySet().removeFirst())
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> event.getAfter().values().remove(1))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> event.getAfter().sequencedValues().removeFirst())
                .isInstanceOf(UnsupportedOperationException.class);

        assertThat(event.getAfter()).hasSize(2);
    }

    @Test
    void detectsSingleChangedField() {
        GXCdcEvent event = GXCdcEvent.fromPayload(Dict.create()
                .set("op", "u")
                .set("before", Dict.create().set("id", 1).set("updated_at", "old"))
                .set("after", Dict.create().set("id", 1).set("updated_at", "new")), "order", "{}");

        assertThat(event.isOnlyChanged("updated_at")).isTrue();
        assertThat(event.isOnlyChanged("id")).isFalse();
        assertThat(event.isOnlyChanged(null)).isFalse();
    }

    @Test
    void copiesPayloadMapsDefensivelyWhenSourceIsMutated() {
        Dict after = Dict.create().set("id", 1);
        Dict payload = Dict.create().set("op", "c").set("after", after);

        GXCdcEvent event = GXCdcEvent.fromPayload(payload, "order", "{}");
        after.set("id", 99);

        assertThat(event.getAfter().getInt("id")).isEqualTo(1);
        assertThat(event.getOperation()).isEqualTo(GXCdcOperation.CREATE);
    }

    @Test
    void keepsNestedDictReadableWhenPayloadIsWrapped() {
        GXCdcEvent event = GXCdcEvent.fromPayload(Dict.create()
                .set("op", "c")
                .set("after", Dict.create().set("extra", Dict.create().set("id", 7))), "order", "{}");

        assertThat(event.getAfter().get("extra")).isInstanceOf(Dict.class);
        assertThat(((Dict) event.getAfter().get("extra")).getInt("id")).isEqualTo(7);
    }

    @Test
    void keepsNestedSetWhenPayloadIsWrapped() {
        Set<String> tags = new LinkedHashSet<>(List.of("a", "b"));

        GXCdcEvent event = event(Dict.create().set("tags", tags), Dict.create().set("tags", tags));

        assertThat(event.getAfter().get("tags")).isInstanceOf(Set.class);
        Set<String> snapshot = new LinkedHashSet<>();
        ((Set<?>) event.getAfter().get("tags")).forEach(value -> snapshot.add(String.valueOf(value)));
        assertThat(snapshot).containsExactly("a", "b");
        assertThatThrownBy(() -> ((Set<Object>) event.getAfter().get("tags")).add("c"))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void copiesArrayWhenPayloadIsWrapped() {
        int[] values = {1, 2};

        GXCdcEvent event = event(Dict.create().set("values", values), Dict.create().set("values", values));

        assertThat(event.getAfter().get("values")).isNotSameAs(values);
        assertThat(((List<?>) event.getAfter().get("values")).size()).isEqualTo(2);
        values[0] = 99;
        assertThat(((List<?>) event.getAfter().get("values")).get(0)).isEqualTo(1);
    }

    @Test
    void rejectsReferenceCycleWhenPayloadIsSelfReferential() {
        Dict cyclic = Dict.create();
        cyclic.set("self", cyclic);

        assertThatThrownBy(() -> event(cyclic))
                .as("a cycle must be a controlled failure, not StackOverflowError")
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("cycle");
    }

    @Test
    void rejectsPayloadWhenNestingExceedsBudget() {
        Dict root = Dict.create();
        Dict current = root;
        for (int depth = 0; depth < 80; depth++) {
            Dict next = Dict.create();
            current.set("next", next);
            current = next;
        }

        assertThatThrownBy(() -> event(root))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("depth");
    }

    @Test
    void resolvesTimestampsWhenSnakeCaseOrCamelCase() {
        GXCdcEvent snake = GXCdcEvent.fromPayload(Dict.create().set("op", "c").set("ts_ms", 1710000000000L), "order", "{}");
        GXCdcEvent camel = GXCdcEvent.fromPayload(Dict.create().set("op", "c").set("tsMs", 1710000000001L), "order", "{}");

        assertThat(snake.getTsMs()).isEqualTo("1710000000000");
        assertThat(camel.getTsMs()).isEqualTo("1710000000001");
    }

    @Test
    void returnsNullOperationWhenCodeIsUnknown() {
        GXCdcEvent event = GXCdcEvent.fromPayload(Dict.create().set("op", "x"), "order", "{}");

        assertThat(event.getOperation()).isNull();
        assertThat(event.getBefore()).isEmpty();
        assertThat(event.getAfter()).isEmpty();
        assertThat(event.getSource()).isEmpty();
        assertThat(event.getTransaction()).isEmpty();
    }

    @Test
    void supportsNullValuesWhenPayloadIsWrapped() {
        Dict after = Dict.create().set("id", 1);
        after.put("deleted_at", null);

        GXCdcEvent event = event(after);

        assertThat(event.getAfter()).containsKey("deleted_at");
        assertThat(event.getAfter().getObj("deleted_at")).isNull();
        assertThat(event.getAfter().entrySet().iterator().next().getKey()).isNotBlank();
    }

    @Test
    void returnsWritableCopyWhenCloneIsCalled() {
        GXCdcEvent event = event(Dict.create().set("id", 1));

        Dict copy = event.getAfter().clone();
        copy.put("id", 2);

        assertThat(copy.getInt("id")).isEqualTo(2);
        assertThat(event.getAfter().getInt("id")).isEqualTo(1);
    }

    private GXCdcEvent event(Dict after) {
        return event(after, Dict.create());
    }

    private GXCdcEvent event(Dict after, Dict before) {
        return GXCdcEvent.fromPayload(Dict.create().set("op", "c").set("before", before).set("after", after),
                "order", "{}");
    }
}
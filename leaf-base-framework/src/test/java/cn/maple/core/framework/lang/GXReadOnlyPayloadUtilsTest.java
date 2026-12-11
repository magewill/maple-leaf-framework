package cn.maple.core.framework.lang;

import cn.hutool.core.lang.Dict;
import org.junit.jupiter.api.Test;

import java.util.AbstractMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GXReadOnlyPayloadUtilsTest {
    @Test
    void rejectsMapMutatorsWhenSnapshotIsShared() {
        Dict snapshot = GXReadOnlyPayloadUtils.wrap(Dict.create().set("id", 1));

        assertThatThrownBy(() -> snapshot.put("id", 2)).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> snapshot.putAll(Map.of("id", 2))).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> snapshot.remove("id")).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> snapshot.clear()).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> snapshot.replace("id", 2)).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> snapshot.putIfAbsent("id", 2)).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> snapshot.compute("id", (key, value) -> 2))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> snapshot.merge("id", 2, (oldValue, newValue) -> newValue))
                .isInstanceOf(UnsupportedOperationException.class);

        assertThat(snapshot.getInt("id")).isEqualTo(1);
    }

    @Test
    void rejectsSequencedMutatorsThatBypassPut() {
        Dict snapshot = GXReadOnlyPayloadUtils.wrap(Dict.create().set("id", 1).set("name", "a"));

        assertThatThrownBy(() -> snapshot.replaceAll((key, value) -> "mutated"))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> snapshot.putFirst("first", 1)).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> snapshot.putLast("last", 1)).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(snapshot::pollFirstEntry).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(snapshot::pollLastEntry).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> snapshot.reversed().put("reversed", 1))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> snapshot.reversed().entrySet().removeIf(entry -> true))
                .isInstanceOf(UnsupportedOperationException.class);

        assertThat(snapshot).hasSize(2);
    }

    @Test
    void rejectsViewMutationsWhenSnapshotIsShared() {
        Dict snapshot = GXReadOnlyPayloadUtils.wrap(Dict.create().set("id", 1).set("name", "a"));

        assertThatThrownBy(() -> snapshot.entrySet().iterator().next().setValue(9))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> snapshot.sequencedEntrySet().removeFirst())
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> snapshot.sequencedEntrySet().getFirst().setValue(9))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> snapshot.keySet().remove("id")).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> snapshot.sequencedKeySet().removeFirst())
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> snapshot.values().remove(1)).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> snapshot.sequencedValues().removeFirst())
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void keepsNestedTypesWhenSnapshotIsBuilt() {
        Dict source = Dict.create()
                .set("nested", Dict.create().set("id", 7))
                .set("tags", new LinkedHashSet<>(List.of("a", "b")));
        Dict snapshot = GXReadOnlyPayloadUtils.wrap(source);

        assertThat(snapshot.get("nested")).isInstanceOf(Dict.class);
        assertThat(((Dict) snapshot.get("nested")).getInt("id")).isEqualTo(7);
        assertThat(snapshot.get("tags")).isInstanceOf(Set.class);
        assertThatThrownBy(() -> ((Set<Object>) snapshot.get("tags")).add("c"))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void copiesArrayWhenSnapshotIsBuilt() {
        int[] values = {1, 2};
        Dict snapshot = GXReadOnlyPayloadUtils.wrap(Dict.create().set("values", values));

        assertThat(snapshot.get("values")).isNotSameAs(values);
        values[0] = 99;
        assertThat(((List<?>) snapshot.get("values")).get(0)).isEqualTo(1);
    }

    @Test
    void supportsNullValuesWhenSnapshotIsBuilt() {
        Dict source = Dict.create();
        source.put("deleted_at", null);

        Dict snapshot = GXReadOnlyPayloadUtils.wrap(source);

        assertThat(snapshot).containsKey("deleted_at");
        assertThat(snapshot.getObj("deleted_at")).isNull();
        assertThat(snapshot.entrySet()).hasSize(1);
    }

    @Test
    void keepsSharedReferencesWhenValueAppearsTwice() {
        Dict shared = Dict.create().set("id", 1);
        Dict snapshot = GXReadOnlyPayloadUtils.wrap(Dict.create().set("a", shared).set("b", shared));

        assertThat(snapshot.get("a")).isSameAs(snapshot.get("b"));
    }

    @Test
    void rejectsReferenceCycleWhenPayloadIsSelfReferential() {
        Dict cyclic = Dict.create();
        cyclic.set("self", cyclic);

        assertThatThrownBy(() -> GXReadOnlyPayloadUtils.wrap(cyclic))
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

        assertThatThrownBy(() -> GXReadOnlyPayloadUtils.wrap(root))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("depth");
    }

    @Test
    void reportsReadOnlyWhenSnapshotIsBuilt() {
        assertThat(GXReadOnlyPayloadUtils.isReadOnly(GXReadOnlyPayloadUtils.wrap(Dict.create()))).isTrue();
        assertThat(GXReadOnlyPayloadUtils.isReadOnly(Dict.create())).isFalse();
        assertThat(GXReadOnlyPayloadUtils.isReadOnly(null)).isFalse();
    }

    @Test
    void returnsWritableCopyWhenCloneIsCalled() {
        Dict snapshot = GXReadOnlyPayloadUtils.wrap(Dict.create().set("id", 1));

        Dict copy = snapshot.clone();
        copy.put("id", 2);

        assertThat(copy.getInt("id")).isEqualTo(2);
        assertThat(snapshot.getInt("id")).isEqualTo(1);
    }

    @Test
    void returnsEmptySnapshotWhenPayloadIsNull() {
        Dict snapshot = GXReadOnlyPayloadUtils.wrap(null);

        assertThat(snapshot).isEmpty();
        assertThatThrownBy(() -> snapshot.put("id", 1)).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void keepsEntryOrderWhenSnapshotIsBuilt() {
        Dict snapshot = GXReadOnlyPayloadUtils.wrap(Dict.create().set("b", 2).set("a", 1));

        assertThat(snapshot.sequencedKeySet()).containsExactly("b", "a");
        assertThat(snapshot.reversed().sequencedKeySet()).containsExactly("a", "b");
        assertThat(snapshot.entrySet().iterator().next()).isEqualTo(new AbstractMap.SimpleImmutableEntry<>("b", 2));
    }

    @Test
    void wrapsSharedEntityListOnceWhenPublishedUnderTwoKeys() {
        List<Dict> entities = List.of(Dict.create().set("id", 1L), Dict.create().set("id", 2L));
        Dict payload = Dict.create()
                .set("operation", "saveBatch")
                .set("entityData", entities)
                .set("batchEntities", entities);

        Dict wrapped = GXReadOnlyPayloadUtils.wrap(payload);

        assertThat(wrapped.get("entityData"))
                .as("one entity list published under two keys must be copied once")
                .isSameAs(wrapped.get("batchEntities"));
        assertThat((List<?>) wrapped.get("batchEntities")).hasSize(2);
        assertThatThrownBy(() -> wrapped.set("operation", "hacked"))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void exposesNullValuedEntryAsReadOnlyWhenPayloadHasNullValue() {
        Dict wrapped = GXReadOnlyPayloadUtils.wrap(
                Dict.create().set("operation", "saveBatch").set("optionalValue", null));

        Map.Entry<String, Object> nullValueEntry = wrapped.entrySet().stream()
                .filter(entry -> "optionalValue".equals(entry.getKey()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("The null-valued entry must be visible"));

        assertThat(nullValueEntry.getValue()).isNull();
        assertThatThrownBy(() -> nullValueEntry.setValue("hacked"))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void keepsOriginalPayloadWritableWhenSnapshotIsBuilt() {
        List<Dict> entities = List.of(Dict.create().set("id", 1L));
        Dict payload = Dict.create().set("operation", "saveBatch").set("batchEntities", entities);

        GXReadOnlyPayloadUtils.wrap(payload);

        payload.set("operation", "still-writable");
        assertThat(payload.getStr("operation")).isEqualTo("still-writable");
        assertThat(entities.getFirst().getLong("id")).isEqualTo(1L);
    }
}
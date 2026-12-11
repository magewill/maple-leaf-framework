package cn.maple.core.framework.lang;

import cn.hutool.core.lang.Dict;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Array;
import java.util.AbstractMap;
import java.util.AbstractSet;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.SequencedCollection;
import java.util.SequencedMap;
import java.util.SequencedSet;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Builds a single read-only snapshot that can be shared by several listeners.
 *
 * <p>A payload is produced once and delivered to every listener. Copying it per listener keeps the
 * listeners isolated but doubles memory for large payloads; this utility copies once into read-only
 * containers, so every listener shares the same snapshot and any mutation attempt fails instead of
 * leaking into another listener's view.</p>
 *
 * <p>The snapshot rejects <em>every</em> write, including the {@link SequencedMap} entry points that
 * bypass {@code put} ({@code putFirst}, {@code putLast}, {@code pollFirstEntry},
 * {@code pollLastEntry}, {@code replaceAll}, {@code reversed}) and the {@code sequenced*} views.
 * Nested {@link Dict}, {@link Map}, {@link Set}, {@link Collection} and arrays are wrapped
 * recursively; a {@link Set} stays a set, a {@link Map} keeps its iteration order, and array
 * elements are copied instead of shared.</p>
 *
 * <p>Mutable leaf values such as {@link java.util.Date} or custom objects are shared by reference:
 * the snapshot guarantees that the container structure cannot be modified, not that every leaf is
 * immutable. Callers holding such values must not mutate them after publishing.</p>
 */
public final class GXReadOnlyPayloadUtils {
    private static final int MAX_DEPTH = 64;

    private static final int MAX_NODES = 100_000;

    private static final String READ_ONLY_MESSAGE =
            "Payload is a shared read-only snapshot; deep-copy it before modifying";

    private GXReadOnlyPayloadUtils() {
    }

    /**
     * @param payload source payload, never null
     * @return read-only snapshot; a null or non map-shaped value yields an empty snapshot
     * @throws IllegalArgumentException when the payload contains a reference cycle or exceeds the
     *                                  depth or node budget
     */
    public static Dict wrap(@Nullable Dict payload) {
        if (payload == null) {
            return new ReadOnlyDict();
        }
        return new Context().dict(payload, 0);
    }

    /**
     * Whether the dict is already a shared read-only snapshot built by {@link #wrap(Dict)}.
     *
     * <p>The dispatch layer must not copy such a snapshot with a generic converter: Hutool rebuilds
     * a plain mutable {@code Dict}, which would silently hand every listener a writable top-level
     * payload and break the read-only contract.</p>
     */
    public static boolean isReadOnly(@Nullable Dict payload) {
        return payload instanceof ReadOnlyDict;
    }

    private static UnsupportedOperationException readOnly() {
        return new UnsupportedOperationException(READ_ONLY_MESSAGE);
    }

    /**
     * Tracks the containers already snapshotted and the ones still being built, so shared references
     * are copied once while a reference back to an ancestor is reported as a cycle.
     */
    private static final class Context {
        private final Map<Object, Object> done = new IdentityHashMap<>();

        private final Set<Object> inProgress = Collections.newSetFromMap(new IdentityHashMap<>());

        private int nodes;

        Dict dict(Dict source, int depth) {
            Object existing = done.get(source);
            if (existing != null) {
                return (Dict) existing;
            }
            enter(source, depth);
            ReadOnlyDict snapshot = new ReadOnlyDict();
            try {
                source.forEach((key, value) -> snapshot.seed(key, value(value, depth + 1)));
            } finally {
                inProgress.remove(source);
            }
            done.put(source, snapshot);
            return snapshot;
        }

        private @Nullable Object value(@Nullable Object value, int depth) {
            if (value == null) {
                return null;
            }
            Object existing = done.get(value);
            if (existing != null) {
                return existing;
            }
            if (value instanceof Dict dict) {
                return dict(dict, depth);
            }
            if (value instanceof Map<?, ?> map) {
                return map(map, depth);
            }
            if (value instanceof Set<?> set) {
                return set(set, depth);
            }
            if (value instanceof Collection<?> collection) {
                return collection(collection, depth);
            }
            if (value.getClass().isArray()) {
                return array(value, depth);
            }
            count(depth);
            return value;
        }

        private Map<Object, Object> map(Map<?, ?> source, int depth) {
            enter(source, depth);
            Map<Object, Object> snapshot = new LinkedHashMap<>(source.size() * 2);
            try {
                source.forEach((key, nested) -> snapshot.put(value(key, depth + 1), value(nested, depth + 1)));
            } finally {
                inProgress.remove(source);
            }
            Map<Object, Object> readOnly = Collections.unmodifiableMap(snapshot);
            done.put(source, readOnly);
            return readOnly;
        }

        private Set<Object> set(Set<?> source, int depth) {
            enter(source, depth);
            LinkedHashSet<Object> snapshot = new LinkedHashSet<>(source.size() * 2);
            try {
                source.forEach(nested -> snapshot.add(value(nested, depth + 1)));
            } finally {
                inProgress.remove(source);
            }
            Set<Object> readOnly = Collections.unmodifiableSequencedSet(snapshot);
            done.put(source, readOnly);
            return readOnly;
        }

        private List<Object> collection(Collection<?> source, int depth) {
            enter(source, depth);
            List<Object> snapshot = new ArrayList<>(source.size());
            try {
                source.forEach(nested -> snapshot.add(value(nested, depth + 1)));
            } finally {
                inProgress.remove(source);
            }
            List<Object> readOnly = Collections.unmodifiableList(snapshot);
            done.put(source, readOnly);
            return readOnly;
        }

        private List<Object> array(Object source, int depth) {
            enter(source, depth);
            int length = Array.getLength(source);
            List<Object> snapshot = new ArrayList<>(length);
            try {
                for (int index = 0; index < length; index++) {
                    snapshot.add(value(Array.get(source, index), depth + 1));
                }
            } finally {
                inProgress.remove(source);
            }
            List<Object> readOnly = Collections.unmodifiableList(snapshot);
            done.put(source, readOnly);
            return readOnly;
        }

        private void enter(Object source, int depth) {
            if (!inProgress.add(source)) {
                throw new IllegalArgumentException("Payload contains a reference cycle");
            }
            count(depth);
        }

        private void count(int depth) {
            if (depth > MAX_DEPTH) {
                throw new IllegalArgumentException("Payload nesting depth exceeds " + MAX_DEPTH);
            }
            if (++nodes > MAX_NODES) {
                throw new IllegalArgumentException("Payload exceeds " + MAX_NODES + " values");
            }
        }
    }

    /**
     * Read-only {@link Dict} over an immutable snapshot.
     *
     * <p>Backed by the {@link LinkedHashMap} storage inherited from {@link Dict}, but every mutator
     * and every sequenced view is overridden: {@code LinkedHashMap} writes through private links for
     * {@code replaceAll}, {@code putFirst}/{@code putLast}, {@code pollFirstEntry}/{@code
     * pollLastEntry} and the {@code sequenced*} views, so relying on {@code put}/{@code remove} alone
     * would leave several silent write paths.</p>
     */
    private static final class ReadOnlyDict extends Dict {
        private static final long serialVersionUID = 1L;

        private transient volatile SequencedSet<Map.Entry<String, Object>> entryView;

        private transient volatile SequencedSet<String> keyView;

        private transient volatile SequencedCollection<Object> valueView;

        private transient volatile SequencedMap<String, Object> reversedView;

        private ReadOnlyDict() {
            super(0);
        }

        private void seed(String key, @Nullable Object value) {
            super.put(key, value);
        }

        @Override
        public SequencedSet<Map.Entry<String, Object>> sequencedEntrySet() {
            SequencedSet<Map.Entry<String, Object>> view = entryView;
            if (view == null) {
                view = new ReadOnlyEntrySet(super.sequencedEntrySet());
                entryView = view;
            }
            return view;
        }

        @Override
        public SequencedSet<String> sequencedKeySet() {
            SequencedSet<String> view = keyView;
            if (view == null) {
                view = Collections.unmodifiableSequencedSet(super.sequencedKeySet());
                keyView = view;
            }
            return view;
        }

        @Override
        public SequencedCollection<Object> sequencedValues() {
            SequencedCollection<Object> view = valueView;
            if (view == null) {
                view = Collections.unmodifiableSequencedCollection(super.sequencedValues());
                valueView = view;
            }
            return view;
        }

        @Override
        public SequencedMap<String, Object> reversed() {
            SequencedMap<String, Object> view = reversedView;
            if (view == null) {
                view = Collections.unmodifiableSequencedMap(super.reversed());
                reversedView = view;
            }
            return view;
        }

        /**
         * @return writable shallow copy, so a listener can derive its own view without touching the
         *         shared snapshot
         */
        @Override
        public Dict clone() {
            return new Dict(this);
        }

        @Override
        public Dict set(String attr, Object value) {
            throw readOnly();
        }

        @Override
        public Dict setIgnoreNull(String attr, Object value) {
            throw readOnly();
        }

        @Override
        public Dict setFields(cn.hutool.core.lang.func.Func0<?>... fields) {
            throw readOnly();
        }

        @Override
        public Object put(String key, Object value) {
            throw readOnly();
        }

        @Override
        public void putAll(Map<? extends String, ?> map) {
            throw readOnly();
        }

        @Override
        public Object remove(Object key) {
            throw readOnly();
        }

        @Override
        public boolean remove(Object key, Object value) {
            throw readOnly();
        }

        @Override
        public void clear() {
            throw readOnly();
        }

        @Override
        public boolean replace(String key, Object oldValue, Object newValue) {
            throw readOnly();
        }

        @Override
        public Object replace(String key, Object value) {
            throw readOnly();
        }

        @Override
        public void replaceAll(BiFunction<? super String, ? super Object, ?> function) {
            throw readOnly();
        }

        @Override
        public Object putIfAbsent(String key, Object value) {
            throw readOnly();
        }

        @Override
        public Object computeIfAbsent(String key, Function<? super String, ?> mappingFunction) {
            throw readOnly();
        }

        @Override
        public Object computeIfPresent(String key,
                                       BiFunction<? super String, ? super Object, ?> remappingFunction) {
            throw readOnly();
        }

        @Override
        public Object compute(String key,
                              BiFunction<? super String, ? super Object, ?> remappingFunction) {
            throw readOnly();
        }

        @Override
        public Object merge(String key, Object value,
                            BiFunction<? super Object, ? super Object, ?> remappingFunction) {
            throw readOnly();
        }

        @Override
        public Object putFirst(String key, Object value) {
            throw readOnly();
        }

        @Override
        public Object putLast(String key, Object value) {
            throw readOnly();
        }

        @Override
        public Map.Entry<String, Object> pollFirstEntry() {
            throw readOnly();
        }

        @Override
        public Map.Entry<String, Object> pollLastEntry() {
            throw readOnly();
        }

        @Override
        public <T extends Dict> void removeEqual(T dict, String... keys) {
            throw readOnly();
        }
    }

    /**
     * Entry view that hands out immutable copies on iteration, so {@code entry.setValue(...)} cannot
     * bypass the read-only contract, and that never hashes values while being built.
     */
    private static final class ReadOnlyEntrySet extends AbstractSet<Map.Entry<String, Object>>
            implements SequencedSet<Map.Entry<String, Object>> {
        private final SequencedSet<Map.Entry<String, Object>> delegate;

        private ReadOnlyEntrySet(SequencedSet<Map.Entry<String, Object>> delegate) {
            this.delegate = delegate;
        }

        @Override
        public Iterator<Map.Entry<String, Object>> iterator() {
            Iterator<Map.Entry<String, Object>> entries = delegate.iterator();
            return new Iterator<>() {
                @Override
                public boolean hasNext() {
                    return entries.hasNext();
                }

                @Override
                public Map.Entry<String, Object> next() {
                    return immutableCopy(entries.next());
                }

                @Override
                public void remove() {
                    throw readOnly();
                }
            };
        }

        @Override
        public int size() {
            return delegate.size();
        }

        @Override
        public boolean contains(Object value) {
            return delegate.contains(value);
        }

        @Override
        public boolean remove(Object value) {
            throw readOnly();
        }

        @Override
        public boolean removeAll(Collection<?> values) {
            throw readOnly();
        }

        @Override
        public boolean retainAll(Collection<?> values) {
            throw readOnly();
        }

        @Override
        public boolean removeIf(Predicate<? super Map.Entry<String, Object>> filter) {
            throw readOnly();
        }

        @Override
        public void clear() {
            throw readOnly();
        }

        @Override
        public void addFirst(Map.Entry<String, Object> value) {
            throw readOnly();
        }

        @Override
        public void addLast(Map.Entry<String, Object> value) {
            throw readOnly();
        }

        @Override
        public Map.Entry<String, Object> removeFirst() {
            throw readOnly();
        }

        @Override
        public Map.Entry<String, Object> removeLast() {
            throw readOnly();
        }

        @Override
        public Map.Entry<String, Object> getFirst() {
            return immutableCopy(delegate.getFirst());
        }

        @Override
        public Map.Entry<String, Object> getLast() {
            return immutableCopy(delegate.getLast());
        }

        @Override
        public SequencedSet<Map.Entry<String, Object>> reversed() {
            return new ReadOnlyEntrySet(delegate.reversed());
        }

        private Map.Entry<String, Object> immutableCopy(Map.Entry<String, Object> entry) {
            return new AbstractMap.SimpleImmutableEntry<>(entry.getKey(), entry.getValue());
        }
    }
}
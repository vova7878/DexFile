package com.v7878.collections;

import com.v7878.dex.util.EmptyArrays;

import java.util.AbstractList;
import java.util.Arrays;
import java.util.Collections;
import java.util.ConcurrentModificationException;
import java.util.Iterator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Spliterator;
import java.util.Spliterators;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

/**
 * An indexed map with constant-time positional access and logarithmic lookup.
 * Insertion and removal can shift subsequent indices.
 */
public final class ArrayIndexedMap<K extends Comparable<? super K>, V>
        extends AbstractIndexedMap<K, V> {
    private Object[] keys;
    private Object[] values;
    private final int offset;
    private int size;
    private boolean frozen;
    private int revision;

    /**
     * Creates an empty writable map.
     */
    public ArrayIndexedMap() {
        this(0);
    }

    /**
     * Creates an empty writable map with the requested capacity.
     * Nonpositive capacities reserve no space.
     */
    public ArrayIndexedMap(int initialCapacity) {
        if (initialCapacity <= 0) {
            this.keys = EmptyArrays.OBJECT;
            this.values = EmptyArrays.OBJECT;
        } else {
            this.keys = new Object[initialCapacity];
            this.values = new Object[initialCapacity];
        }
        this.offset = 0;
        this.size = 0;
        this.frozen = false;
    }

    /**
     * Creates a writable shallow copy, even if {@code other} is frozen.
     */
    public ArrayIndexedMap(ArrayIndexedMap<K, V> other) {
        var length = other.size;
        this.size = length;
        if (length == 0) {
            this.keys = EmptyArrays.OBJECT;
            this.values = EmptyArrays.OBJECT;
        } else {
            this.keys = Arrays.copyOfRange(other.keys,
                    other.offset, other.offset + length);
            this.values = Arrays.copyOfRange(other.values,
                    other.offset, other.offset + length);
        }
        this.offset = 0;
        this.frozen = false;
        this.revision = 0;
    }

    // Only frozen windows may have a nonzero offset.
    ArrayIndexedMap(Object[] keys, Object[] values, int offset, int size,
                    boolean frozen) {
        this.keys = keys;
        this.values = values;
        this.offset = offset;
        this.size = size;
        this.frozen = frozen;
    }

    private static final ArrayIndexedMap<?, ?> EMPTY = new ArrayIndexedMap<>(
            EmptyArrays.OBJECT, EmptyArrays.OBJECT, 0, 0, true);

    @SuppressWarnings("unchecked")
    static <K extends Comparable<? super K>, V> ArrayIndexedMap<K, V> empty() {
        return (ArrayIndexedMap<K, V>) EMPTY;
    }

    @Override
    public ArrayIndexedMap<K, V> duplicate() {
        return frozen ? this : new ArrayIndexedMap<>(this);
    }

    @Override
    public ArrayIndexedMap<K, V> freeze() {
        if (frozen) {
            return this;
        }
        trimToSize();
        frozen = true;
        return this;
    }

    @Override
    boolean isFrozen() {
        return frozen;
    }

    private void checkWritable() {
        if (frozen) {
            throw new UnsupportedOperationException();
        }
    }

    private void checkUnmodified(int expected) {
        checkWritable();
        if (revision != expected) {
            throw new ConcurrentModificationException();
        }
    }

    /**
     * Reserves space for at least {@code minCapacity} mappings.
     *
     * @throws UnsupportedOperationException if frozen
     */
    public void ensureCapacity(int minCapacity) {
        checkWritable();
        if (keys.length - offset < minCapacity) {
            keys = Arrays.copyOf(keys, offset + minCapacity);
            values = Arrays.copyOf(values, offset + minCapacity);
        }
    }

    /**
     * Releases unused capacity.
     *
     * @return whether capacity decreased
     * @throws UnsupportedOperationException if frozen
     */
    public boolean trimToSize() {
        checkWritable();
        int length = offset + size;
        if (keys.length > length) {
            keys = Arrays.copyOf(keys, length);
            values = Arrays.copyOf(values, length);
            return true;
        }
        return false;
    }

    @SuppressWarnings("unchecked")
    @Override
    K keyElementAt(int index) {
        return (K) keys[offset + index];
    }

    @SuppressWarnings("unchecked")
    @Override
    V valueElementAt(int index) {
        return (V) values[offset + index];
    }

    private void checkNotEmpty() {
        if (size == 0) {
            throw new NoSuchElementException();
        }
    }

    @Override
    public int size() {
        return size;
    }

    @Override
    public int indexOfKey(K key) {
        Objects.requireNonNull(key);
        return search(key);
    }

    // ArraySupport returns absolute indices; the container's indices are
    // relative to the window offset
    private int search(Object key) {
        int i = ArraySupport.binarySearch(keys, offset, offset + size, key);
        return i >= 0 ? i - offset : i + offset;
    }

    @Override
    public boolean containsKey(K key) {
        return indexOfKey(key) >= 0;
    }

    @Override
    public boolean containsKeyExactly(K key) {
        int i = indexOfKey(key);
        return i >= 0 && Objects.equals(keyElementAt(i), key);
    }

    @Override
    public V get(K key) {
        int i = indexOfKey(key);
        return i >= 0 ? valueElementAt(i) : null;
    }

    @Override
    public V getOrDefault(K key, V defaultValue) {
        int i = indexOfKey(key);
        return i >= 0 ? valueElementAt(i) : defaultValue;
    }

    @Override
    public K keyAt(int index) {
        Objects.checkIndex(index, size);
        return keyElementAt(index);
    }

    @Override
    public V valueAt(int index) {
        Objects.checkIndex(index, size);
        return valueElementAt(index);
    }

    @Override
    public Entry<K, V> entryAt(int index) {
        Objects.checkIndex(index, size);
        return new Entry<>(keyElementAt(index), valueElementAt(index));
    }

    @Override
    public boolean containsValue(Object value) {
        for (int i = 0; i < size; i++) {
            if (Objects.equals(values[offset + i], value)) {
                return true;
            }
        }
        return false;
    }

    private void insertAt(int index, K key, V value) {
        checkWritable();
        keys = ArraySupport.insert(keys, offset + size, offset + index, key);
        values = ArraySupport.insert(values, offset + size, offset + index,
                value);
        size++;
        revision++;
    }

    @Override
    public V put(K key, V value) {
        checkWritable();
        int i = indexOfKey(key);
        if (i >= 0) {
            return setValueAtRaw(i, value);
        }
        insertAt(~i, key, value);
        return null;
    }

    @SuppressWarnings("unchecked")
    private V setValueAtRaw(int index, V value) {
        checkWritable();
        var out = (V) values[offset + index];
        values[offset + index] = value;
        revision++;
        return out;
    }

    @Override
    public V append(K key, V value) {
        checkWritable();
        Objects.requireNonNull(key);
        if (size == 0) {
            insertAt(0, key, value);
            return null;
        }
        int out = keyElementAt(size - 1).compareTo(key);
        if (out < 0) {
            insertAt(size, key, value);
            return null;
        }
        return put(key, value);
    }

    @Override
    public void putAll(Iterable<? extends Entry<K, V>> entries) {
        if (entries == null) {
            return;
        }
        checkWritable();
        for (var entry : entries) {
            put(entry.key(), entry.value());
        }
    }

    @Override
    public V putIfAbsent(K key, V value) {
        int i = indexOfKey(key);
        if (i >= 0) {
            return valueElementAt(i);
        }
        checkWritable();
        insertAt(~i, key, value);
        return null;
    }

    @Override
    public boolean replace(K key, V value) {
        int i = indexOfKey(key);
        if (i < 0) {
            return false;
        }
        checkWritable();
        setValueAtRaw(i, value);
        return true;
    }

    @Override
    public boolean replace(K key, V oldValue, V newValue) {
        int i = indexOfKey(key);
        if (i < 0 || !Objects.equals(valueElementAt(i), oldValue)) {
            return false;
        }
        checkWritable();
        setValueAtRaw(i, newValue);
        return true;
    }

    @Override
    public V computeIfAbsent(K key,
                             Function<? super K, ? extends V> mappingFunction) {
        Objects.requireNonNull(key);
        Objects.requireNonNull(mappingFunction);
        int i = indexOfKey(key);
        if (i >= 0) {
            return valueElementAt(i);
        }
        checkWritable();
        int expected = revision;
        return applyResult(expected, i, key, mappingFunction.apply(key));
    }

    @Override
    public V computeIfPresent(K key,
                              BiFunction<? super K, ? super V, ? extends V> remappingFunction) {
        Objects.requireNonNull(key);
        Objects.requireNonNull(remappingFunction);
        int i = indexOfKey(key);
        if (i < 0) {
            return null;
        }
        checkWritable();
        int expected = revision;
        return applyResult(expected, i, key, remappingFunction.apply(key, valueElementAt(i)));
    }

    @Override
    public V compute(K key,
                     BiFunction<? super K, ? super V, ? extends V> remappingFunction) {
        checkWritable();
        Objects.requireNonNull(key);
        Objects.requireNonNull(remappingFunction);
        int i = indexOfKey(key);
        V oldValue = i >= 0 ? valueElementAt(i) : null;
        int expected = revision;
        return applyResult(expected, i, key, remappingFunction.apply(key, oldValue));
    }

    @Override
    public V merge(K key, V value,
                   BiFunction<? super V, ? super V, ? extends V> remappingFunction) {
        checkWritable();
        Objects.requireNonNull(key);
        Objects.requireNonNull(value);
        Objects.requireNonNull(remappingFunction);
        int i = indexOfKey(key);
        int expected = revision;
        V result = i < 0 ? value : remappingFunction.apply(valueElementAt(i), value);
        return applyResult(expected, i, key, result);
    }

    private V applyResult(int expected, int index, K key, V result) {
        checkUnmodified(expected);
        if (result == null) {
            if (index >= 0) {
                removeAtRange(index, index + 1);
            }
        } else if (index >= 0) {
            setValueAtRaw(index, result);
        } else {
            insertAt(~index, key, result);
        }
        return result;
    }

    @Override
    public V remove(K key) {
        checkWritable();
        int i = indexOfKey(key);
        if (i < 0) {
            return null;
        }
        var out = valueElementAt(i);
        removeAtRange(i, i + 1);
        return out;
    }

    @Override
    public boolean remove(K key, V value) {
        int i = indexOfKey(key);
        if (i < 0 || !Objects.equals(valueElementAt(i), value)) {
            return false;
        }
        checkWritable();
        removeAtRange(i, i + 1);
        return true;
    }

    @Override
    public V removeExactly(K key) {
        checkWritable();
        int i = indexOfKey(key);
        if (i < 0 || !Objects.equals(keyElementAt(i), key)) {
            return null;
        }
        var out = valueElementAt(i);
        removeAtRange(i, i + 1);
        return out;
    }

    @Override
    public boolean removeAll(Iterable<?> elements) {
        if (elements == null) {
            return false;
        }
        return bulkFilter(elements, false);
    }

    @Override
    public boolean retainAll(Iterable<?> elements) {
        if (elements == null) {
            return false;
        }
        return bulkFilter(elements, true);
    }

    @Override
    public boolean removeRange(K fromKey, K toKey) {
        return removeRange(fromKey, true, toKey, false);
    }

    @Override
    public boolean removeRange(K fromKey, boolean fromInclusive,
                               K toKey, boolean toInclusive) {
        checkWritable();
        Objects.requireNonNull(fromKey);
        Objects.requireNonNull(toKey);
        int lo = fromInclusive ? lowerBoundOf(fromKey) : upperBoundOf(fromKey);
        int hi = toInclusive ? upperBoundOf(toKey) : lowerBoundOf(toKey);
        return lo < hi && removeAtRange(lo, hi);
    }

    @Override
    public boolean removeRange(ToIntFunction<? super K> fromComparison,
                               ToIntFunction<? super K> toComparison) {
        return removeRange(fromComparison, true, toComparison, false);
    }

    @Override
    public boolean removeRange(ToIntFunction<? super K> fromComparison,
                               boolean fromInclusive,
                               ToIntFunction<? super K> toComparison,
                               boolean toInclusive) {
        checkWritable();
        Objects.requireNonNull(fromComparison);
        Objects.requireNonNull(toComparison);
        int expected = revision;
        int lo = fromInclusive ? lowerBound(fromComparison)
                : upperBound(fromComparison);
        int hi = toInclusive ? upperBound(toComparison)
                : lowerBound(toComparison);
        checkUnmodified(expected);
        return lo < hi && removeAtRange(lo, hi);
    }

    private boolean bulkFilter(Iterable<?> elements, boolean retain) {
        checkWritable();
        int expected = revision;
        var removed = ArraySupport.removals(keys, size, elements, retain);
        checkUnmodified(expected);
        if (removed.isEmpty()) {
            return false;
        }
        ArraySupport.compact(values, size, removed);
        size = ArraySupport.compact(keys, size, removed);
        revision++;
        return true;
    }

    @Override
    public V removeAt(int index) {
        checkWritable();
        Objects.checkIndex(index, size);
        var out = valueElementAt(index);
        removeAtRange(index, index + 1);
        return out;
    }

    @Override
    public boolean removeAtRange(int fromIndex, int toIndex) {
        checkWritable();
        Objects.checkFromToIndex(fromIndex, toIndex, size);
        if (fromIndex == toIndex) {
            return false;
        }
        ArraySupport.removeRange(keys, size, fromIndex, toIndex);
        ArraySupport.removeRange(values, size, fromIndex, toIndex);
        size -= toIndex - fromIndex;
        revision++;
        return true;
    }

    @Override
    public void clear() {
        removeAtRange(0, size);
    }

    @Override
    public Entry<K, V> pollFirstEntry() {
        checkWritable();
        if (size == 0) {
            return null;
        }
        var out = entryAt(0);
        removeAtRange(0, 1);
        return out;
    }

    @Override
    public Entry<K, V> pollLastEntry() {
        checkWritable();
        if (size == 0) {
            return null;
        }
        var out = entryAt(size - 1);
        removeAtRange(size - 1, size);
        return out;
    }

    @Override
    public K firstKey() {
        checkNotEmpty();
        return keyElementAt(0);
    }

    @Override
    public K lastKey() {
        checkNotEmpty();
        return keyElementAt(size - 1);
    }

    @Override
    public Entry<K, V> firstEntry() {
        return size == 0 ? null : entryAt(0);
    }

    @Override
    public Entry<K, V> lastEntry() {
        return size == 0 ? null : entryAt(size - 1);
    }

    @Override
    public Entry<K, V> lowerEntry(K key) {
        int i = lowerBoundOf(key) - 1;
        return i >= 0 ? entryAt(i) : null;
    }

    @Override
    public Entry<K, V> floorEntry(K key) {
        int i = upperBoundOf(key) - 1;
        return i >= 0 ? entryAt(i) : null;
    }

    @Override
    public Entry<K, V> ceilingEntry(K key) {
        int i = lowerBoundOf(key);
        return i < size ? entryAt(i) : null;
    }

    @Override
    public Entry<K, V> higherEntry(K key) {
        int i = upperBoundOf(key);
        return i < size ? entryAt(i) : null;
    }

    @Override
    public K lowerKey(K key) {
        int i = lowerBoundOf(key) - 1;
        return i >= 0 ? keyElementAt(i) : null;
    }

    @Override
    public K floorKey(K key) {
        int i = upperBoundOf(key) - 1;
        return i >= 0 ? keyElementAt(i) : null;
    }

    @Override
    public K ceilingKey(K key) {
        int i = lowerBoundOf(key);
        return i < size ? keyElementAt(i) : null;
    }

    @Override
    public K higherKey(K key) {
        int i = upperBoundOf(key);
        return i < size ? keyElementAt(i) : null;
    }

    @Override
    public K findKey(ToIntFunction<? super K> comparison) {
        int i = findKeyIndex(comparison);
        return i >= 0 ? keyElementAt(i) : null;
    }

    @Override
    public int findKeyIndex(ToIntFunction<? super K> comparison) {
        Objects.requireNonNull(comparison);
        return search(comparison);
    }

    private int search(ToIntFunction<?> comparison) {
        int i = ArraySupport.binarySearch(keys, offset, offset + size,
                comparison);
        return i >= 0 ? i - offset : i + offset;
    }

    @Override
    public int lowerBound(ToIntFunction<? super K> comparison) {
        int i = findKeyIndex(comparison);
        return i >= 0 ? i : ~i;
    }

    @Override
    public int upperBound(ToIntFunction<? super K> comparison) {
        int i = findKeyIndex(comparison);
        return i >= 0 ? i + 1 : ~i;
    }

    @Override
    public K lowerKey(ToIntFunction<? super K> comparison) {
        int i = lowerBound(comparison) - 1;
        return i >= 0 ? keyElementAt(i) : null;
    }

    @Override
    public K floorKey(ToIntFunction<? super K> comparison) {
        int i = upperBound(comparison) - 1;
        return i >= 0 ? keyElementAt(i) : null;
    }

    @Override
    public K ceilingKey(ToIntFunction<? super K> comparison) {
        int i = lowerBound(comparison);
        return i < size ? keyElementAt(i) : null;
    }

    @Override
    public K higherKey(ToIntFunction<? super K> comparison) {
        int i = upperBound(comparison);
        return i < size ? keyElementAt(i) : null;
    }

    private ArrayIndexedMap<K, V> window(int fromIndex, int toIndex) {
        Objects.checkFromToIndex(fromIndex, toIndex, size);
        if (frozen) {
            return new ArrayIndexedMap<>(keys, values, offset + fromIndex,
                    toIndex - fromIndex, true);
        }
        int length = toIndex - fromIndex;
        if (length == 0) {
            return empty();
        }
        var k = new Object[length];
        var v = new Object[length];
        System.arraycopy(keys, offset + fromIndex, k, 0, length);
        System.arraycopy(values, offset + fromIndex, v, 0, length);
        return new ArrayIndexedMap<>(k, v, 0, length, true);
    }

    @Override
    public ArrayIndexedMap<K, V> subMap(int fromIndex, int toIndex) {
        return window(fromIndex, toIndex);
    }

    @Override
    public ArrayIndexedMap<K, V> subMap(K fromKey, boolean fromInclusive,
                                        K toKey, boolean toInclusive) {
        Objects.requireNonNull(fromKey);
        Objects.requireNonNull(toKey);
        if (fromKey.compareTo(toKey) > 0) {
            throw new IllegalArgumentException("Start key follows end key");
        }
        int lo = fromInclusive ? lowerBoundOf(fromKey)
                : upperBoundOf(fromKey);
        int hi = toInclusive ? upperBoundOf(toKey)
                : lowerBoundOf(toKey);
        return lo > hi ? empty() : window(lo, hi);
    }

    private int lowerBoundOf(K key) {
        int i = indexOfKey(key);
        return i >= 0 ? i : ~i;
    }

    private int upperBoundOf(K key) {
        int i = indexOfKey(key);
        return i >= 0 ? i + 1 : ~i;
    }

    @Override
    public ArrayIndexedMap<K, V> headMap(K toKey, boolean inclusive) {
        Objects.requireNonNull(toKey);
        int hi = inclusive ? upperBoundOf(toKey)
                : lowerBoundOf(toKey);
        return window(0, hi);
    }

    @Override
    public ArrayIndexedMap<K, V> tailMap(K fromKey, boolean inclusive) {
        Objects.requireNonNull(fromKey);
        int lo = inclusive ? lowerBoundOf(fromKey)
                : upperBoundOf(fromKey);
        return window(lo, size);
    }

    @Override
    public ArrayIndexedMap<K, V> subMap(K fromKey, K toKey) {
        return subMap(fromKey, true, toKey, false);
    }

    @Override
    public ArrayIndexedMap<K, V> headMap(K toKey) {
        return headMap(toKey, false);
    }

    @Override
    public ArrayIndexedMap<K, V> tailMap(K fromKey) {
        return tailMap(fromKey, true);
    }

    @Override
    public ArrayIndexedMap<K, V> subMap(
            ToIntFunction<? super K> fromComparison,
            ToIntFunction<? super K> toComparison) {
        Objects.requireNonNull(fromComparison);
        Objects.requireNonNull(toComparison);
        int lo = lowerBound(fromComparison);
        int hi = lowerBound(toComparison);
        return lo > hi ? empty() : window(lo, hi);
    }

    @Override
    public ArrayIndexedMap<K, V> headMap(ToIntFunction<? super K> toComparison) {
        Objects.requireNonNull(toComparison);
        return window(0, lowerBound(toComparison));
    }

    @Override
    public ArrayIndexedMap<K, V> tailMap(
            ToIntFunction<? super K> fromComparison) {
        Objects.requireNonNull(fromComparison);
        return window(lowerBound(fromComparison), size);
    }

    @Override
    public Iterator<Entry<K, V>> iterator() {
        return ArraySupport.iterator(this::size, this::entryAt, false,
                this::checkWritable, this::removeAt);
    }

    @Override
    public void forEach(BiConsumer<? super K, ? super V> action) {
        Objects.requireNonNull(action);
        for (int i = 0; i < size; i++) {
            action.accept(keyElementAt(i), valueElementAt(i));
        }
    }

    @Override
    public Iterator<Entry<K, V>> descendingEntryIterator() {
        return ArraySupport.iterator(this::size, this::entryAt, true,
                this::checkWritable, this::removeAt);
    }

    @Override
    public Iterator<K> keyIterator() {
        return ArraySupport.iterator(this::size, this::keyElementAt, false,
                this::checkWritable, this::removeAt);
    }

    @Override
    public Iterator<K> descendingKeyIterator() {
        return ArraySupport.iterator(this::size, this::keyElementAt, true,
                this::checkWritable, this::removeAt);
    }

    @Override
    public Iterator<V> valueIterator() {
        return ArraySupport.iterator(this::size, this::valueElementAt, false,
                this::checkWritable, this::removeAt);
    }

    @Override
    public IndexedMap<K, V> descendingMap() {
        return new DescendingMapView<>(this);
    }

    @Override
    public IndexedSet<K> keySet() {
        return new KeySetView<>(this, true);
    }

    @Override
    public IndexedSet<Entry<K, V>> entrySet() {
        return new EntrySetView<>(this, true);
    }

    @Override
    public List<V> values() {
        return Collections.unmodifiableList(new ValuesView<>(this));
    }

    /**
     * The backing map presented in reverse: every operation delegates
     * with the bounds, the indices and the navigation directions
     * swapped.
     */
    static final class DescendingMapView<K extends Comparable<? super K>, V>
            extends AbstractIndexedMap<K, V> {
        private final ArrayIndexedMap<K, V> map;

        DescendingMapView(ArrayIndexedMap<K, V> map) {
            this.map = map;
        }

        // a view index maps to the mirrored backing index
        private int rev(int index) {
            return map.size() - 1 - index;
        }

        private int revMiss(int i) {
            return i >= 0 ? rev(i) : ~(map.size() - ~i);
        }

        @Override
        public int size() {
            return map.size();
        }

        @Override
        public IndexedMap<K, V> freeze() {
            map.freeze();
            return this;
        }

        @Override
        boolean isFrozen() {
            return map.isFrozen();
        }

        @Override
        public IndexedMap<K, V> duplicate() {
            return isFrozen() ? this : map.duplicate().descendingMap();
        }

        @Override
        public int indexOfKey(K key) {
            return revMiss(map.indexOfKey(key));
        }

        @Override
        public boolean containsKey(K key) {
            return map.containsKey(key);
        }

        @Override
        public V getOrDefault(K key, V defaultValue) {
            return map.getOrDefault(key, defaultValue);
        }

        @Override
        public boolean containsKeyExactly(K key) {
            return map.containsKeyExactly(key);
        }

        @Override
        public V get(K key) {
            return map.get(key);
        }

        @Override
        K keyElementAt(int index) {
            return map.keyElementAt(rev(index));
        }

        @Override
        V valueElementAt(int index) {
            return map.valueElementAt(rev(index));
        }

        @Override
        public K keyAt(int index) {
            return map.keyAt(rev(index));
        }

        @Override
        public V valueAt(int index) {
            return map.valueAt(rev(index));
        }

        @Override
        public Entry<K, V> entryAt(int index) {
            return map.entryAt(rev(index));
        }

        @Override
        public boolean containsValue(Object value) {
            return map.containsValue(value);
        }

        @Override
        public V put(K key, V value) {
            return map.put(key, value);
        }

        @Override
        public V append(K key, V value) {
            return map.put(key, value);
        }

        @Override
        public void putAll(Iterable<? extends Entry<K, V>> entries) {
            map.putAll(entries);
        }

        @Override
        public V putIfAbsent(K key, V value) {
            return map.putIfAbsent(key, value);
        }

        @Override
        public boolean replace(K key, V value) {
            return map.replace(key, value);
        }

        @Override
        public boolean replace(K key, V oldValue, V newValue) {
            return map.replace(key, oldValue, newValue);
        }

        @Override
        public V computeIfAbsent(K key,
                                 Function<? super K, ? extends V> mappingFunction) {
            return map.computeIfAbsent(key, mappingFunction);
        }

        @Override
        public V computeIfPresent(K key,
                                  BiFunction<? super K, ? super V, ? extends V> remappingFunction) {
            return map.computeIfPresent(key, remappingFunction);
        }

        @Override
        public V compute(K key,
                         BiFunction<? super K, ? super V, ? extends V> remappingFunction) {
            return map.compute(key, remappingFunction);
        }

        @Override
        public V merge(K key, V value,
                       BiFunction<? super V, ? super V, ? extends V> remappingFunction) {
            return map.merge(key, value, remappingFunction);
        }

        @Override
        public V remove(K key) {
            return map.remove(key);
        }

        @Override
        public boolean remove(K key, V value) {
            return map.remove(key, value);
        }

        @Override
        public V removeExactly(K key) {
            return map.removeExactly(key);
        }

        @Override
        public boolean removeAll(Iterable<?> elements) {
            return map.removeAll(elements);
        }

        @Override
        public boolean retainAll(Iterable<?> elements) {
            return map.retainAll(elements);
        }

        @Override
        public boolean removeRange(K fromKey, K toKey) {
            return removeRange(fromKey, true, toKey, false);
        }

        @Override
        public boolean removeRange(K fromKey, boolean fromInclusive,
                                   K toKey, boolean toInclusive) {
            return map.removeRange(toKey, toInclusive, fromKey, fromInclusive);
        }

        @Override
        public boolean removeRange(ToIntFunction<? super K> fromComparison,
                                   ToIntFunction<? super K> toComparison) {
            return removeRange(fromComparison, true, toComparison, false);
        }

        @Override
        public boolean removeRange(ToIntFunction<? super K> fromComparison,
                                   boolean fromInclusive,
                                   ToIntFunction<? super K> toComparison,
                                   boolean toInclusive) {
            return map.removeRange(toComparison, toInclusive,
                    fromComparison, fromInclusive);
        }

        @Override
        public V removeAt(int index) {
            return map.removeAt(rev(index));
        }

        @Override
        public boolean removeAtRange(int fromIndex, int toIndex) {
            return map.removeAtRange(map.size() - toIndex, map.size() - fromIndex);
        }

        @Override
        public void clear() {
            map.clear();
        }

        @Override
        public Entry<K, V> pollFirstEntry() {
            return map.pollLastEntry();
        }

        @Override
        public Entry<K, V> pollLastEntry() {
            return map.pollFirstEntry();
        }

        @Override
        public K firstKey() {
            return map.lastKey();
        }

        @Override
        public K lastKey() {
            return map.firstKey();
        }

        @Override
        public Entry<K, V> firstEntry() {
            return map.lastEntry();
        }

        @Override
        public Entry<K, V> lastEntry() {
            return map.firstEntry();
        }

        @Override
        public K lowerKey(K key) {
            return map.higherKey(key);
        }

        @Override
        public K floorKey(K key) {
            return map.ceilingKey(key);
        }

        @Override
        public K ceilingKey(K key) {
            return map.floorKey(key);
        }

        @Override
        public K higherKey(K key) {
            return map.lowerKey(key);
        }

        @Override
        public Entry<K, V> lowerEntry(K key) {
            return map.higherEntry(key);
        }

        @Override
        public Entry<K, V> floorEntry(K key) {
            return map.ceilingEntry(key);
        }

        @Override
        public Entry<K, V> ceilingEntry(K key) {
            return map.floorEntry(key);
        }

        @Override
        public Entry<K, V> higherEntry(K key) {
            return map.lowerEntry(key);
        }

        @Override
        public K findKey(ToIntFunction<? super K> comparison) {
            return map.findKey(comparison);
        }

        @Override
        public int findKeyIndex(ToIntFunction<? super K> comparison) {
            return revMiss(map.findKeyIndex(comparison));
        }

        @Override
        public int lowerBound(ToIntFunction<? super K> comparison) {
            return map.size() - map.upperBound(comparison);
        }

        @Override
        public int upperBound(ToIntFunction<? super K> comparison) {
            return map.size() - map.lowerBound(comparison);
        }

        @Override
        public K lowerKey(ToIntFunction<? super K> comparison) {
            return map.higherKey(comparison);
        }

        @Override
        public K floorKey(ToIntFunction<? super K> comparison) {
            return map.ceilingKey(comparison);
        }

        @Override
        public K ceilingKey(ToIntFunction<? super K> comparison) {
            return map.floorKey(comparison);
        }

        @Override
        public K higherKey(ToIntFunction<? super K> comparison) {
            return map.lowerKey(comparison);
        }

        @Override
        public IndexedMap<K, V> subMap(int fromIndex, int toIndex) {
            return map.subMap(map.size() - toIndex, map.size() - fromIndex)
                    .descendingMap();
        }

        @Override
        public IndexedMap<K, V> subMap(K fromKey, boolean fromInclusive,
                                       K toKey, boolean toInclusive) {
            return map.subMap(toKey, toInclusive,
                    fromKey, fromInclusive).descendingMap();
        }

        @Override
        public IndexedMap<K, V> headMap(K toKey, boolean inclusive) {
            return map.tailMap(toKey, inclusive).descendingMap();
        }

        @Override
        public IndexedMap<K, V> tailMap(K fromKey, boolean inclusive) {
            return map.headMap(fromKey, inclusive).descendingMap();
        }

        @Override
        public IndexedMap<K, V> subMap(K fromKey, K toKey) {
            return subMap(fromKey, true, toKey, false);
        }

        @Override
        public IndexedMap<K, V> headMap(K toKey) {
            return headMap(toKey, false);
        }

        @Override
        public IndexedMap<K, V> tailMap(K fromKey) {
            return tailMap(fromKey, true);
        }

        @Override
        public IndexedMap<K, V> subMap(
                ToIntFunction<? super K> fromComparison,
                ToIntFunction<? super K> toComparison) {
            int from = lowerBound(fromComparison);
            int to = lowerBound(toComparison);
            return subMap(from, Math.max(from, to));
        }

        @Override
        public IndexedMap<K, V> headMap(
                ToIntFunction<? super K> toComparison) {
            return map.subMap(map.upperBound(toComparison), map.size())
                    .descendingMap();
        }

        @Override
        public IndexedMap<K, V> tailMap(
                ToIntFunction<? super K> fromComparison) {
            return map.subMap(0, map.upperBound(fromComparison))
                    .descendingMap();
        }

        @Override
        public Iterator<Entry<K, V>> iterator() {
            return map.descendingEntryIterator();
        }

        @Override
        public Iterator<Entry<K, V>> descendingEntryIterator() {
            return map.iterator();
        }

        @Override
        public Iterator<K> keyIterator() {
            return map.descendingKeyIterator();
        }

        @Override
        public Iterator<K> descendingKeyIterator() {
            return map.keyIterator();
        }

        @Override
        public Iterator<V> valueIterator() {
            return ArraySupport.iterator(map::size, map::valueElementAt, true,
                    map::checkWritable, map::removeAt);
        }

        @Override
        public IndexedMap<K, V> descendingMap() {
            return map;
        }

        @Override
        public IndexedSet<K> keySet() {
            return new KeySetView<>(this, false);
        }

        @Override
        public IndexedSet<Entry<K, V>> entrySet() {
            return new EntrySetView<>(this, false);
        }

        @Override
        public List<V> values() {
            return Collections.unmodifiableList(new ValuesView<>(this));
        }
    }

    /**
     * The shared shape of the key and entry views: the parent map,
     * the presentation's sort direction and the frozen-only hash
     * cache.
     */
    abstract static sealed class MapSetView<T extends Comparable<? super T>,
            K extends Comparable<? super K>, V> extends AbstractIndexedSet<T>
            permits KeySetView, EntrySetView {
        final AbstractIndexedMap<K, V> map;
        final boolean ascending;

        MapSetView(AbstractIndexedMap<K, V> map, boolean ascending) {
            this.map = map;
            this.ascending = ascending;
        }

        @Override
        public int size() {
            return map.size();
        }

        @Override
        public boolean isEmpty() {
            return map.isEmpty();
        }

        @Override
        public boolean containsExactly(T element) {
            int i = indexOf(element);
            return i >= 0 && Objects.equals(get(i), element);
        }

        @Override
        @SuppressWarnings("unchecked")
        public boolean containsAll(Iterable<?> elements) {
            Objects.requireNonNull(elements);
            for (var element : elements) {
                if (!contains((T) element)) {
                    return false;
                }
            }
            return true;
        }

        @Override
        public IndexedSet<T> freeze() {
            map.freeze();
            return this;
        }

        @Override
        boolean isFrozen() {
            return map.isFrozen();
        }

        @Override
        public IndexedSet<T> duplicate() {
            if (map.isFrozen()) {
                return this;
            }
            var out = new ArrayIndexedSet<T>(size());
            int size = size();
            for (int i = 0; i < size; i++) {
                out.append(get(ascending ? i : size - 1 - i));
            }
            return ascending ? out : out.descendingSet();
        }

        @Override
        public boolean add(T element) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean append(T element) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean addAll(Iterable<? extends T> elements) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void replaceAll(Iterable<? extends T> elements) {
            throw new UnsupportedOperationException();
        }

        @Override
        public T remove(T element) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean removeExactly(T element) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean removeAll(Iterable<?> elements) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean retainAll(Iterable<?> elements) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean removeRange(T fromElement, T toElement) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean removeRange(T fromElement, boolean fromInclusive,
                                   T toElement, boolean toInclusive) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean removeRange(ToIntFunction<? super T> fromComparison,
                                   ToIntFunction<? super T> toComparison) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean removeRange(ToIntFunction<? super T> fromComparison,
                                   boolean fromInclusive,
                                   ToIntFunction<? super T> toComparison,
                                   boolean toInclusive) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean removeIf(Predicate<? super T> filter) {
            throw new UnsupportedOperationException();
        }

        @Override
        public T removeAt(int index) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean removeAtRange(int fromIndex, int toIndex) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void clear() {
            throw new UnsupportedOperationException();
        }

        @Override
        public T pollFirst() {
            throw new UnsupportedOperationException();
        }

        @Override
        public T pollLast() {
            throw new UnsupportedOperationException();
        }

        @Override
        public Iterator<T> iterator() {
            return ArraySupport.iterator(this::size, this::get, false, null, null);
        }

        @Override
        public Iterator<T> descendingIterator() {
            return ArraySupport.iterator(this::size, this::get, true, null, null);
        }

        @Override
        public void forEach(Consumer<? super T> action) {
            Objects.requireNonNull(action);
            for (int i = 0; i < size(); i++) {
                action.accept(get(i));
            }
        }

        @Override
        public Spliterator<T> spliterator() {
            int flags = Spliterator.ORDERED | Spliterator.DISTINCT
                    | Spliterator.NONNULL;
            if (ascending) {
                flags |= Spliterator.SORTED;
            }
            if (map.isFrozen()) {
                flags |= Spliterator.IMMUTABLE;
            }
            return Spliterators.spliterator(iterator(), size(), flags);
        }
    }

    static final class KeySetView<K extends Comparable<? super K>, V>
            extends MapSetView<K, K, V> {

        KeySetView(AbstractIndexedMap<K, V> map, boolean ascending) {
            super(map, ascending);
        }

        @Override
        K elementAt(int index) {
            return map.keyElementAt(index);
        }

        @Override
        public K get(int index) {
            return map.keyAt(index);
        }

        @Override
        public int indexOf(K element) {
            Objects.requireNonNull(element);
            return map.indexOfKey(element);
        }

        @Override
        public K first() {
            return map.firstKey();
        }

        @Override
        public K last() {
            return map.lastKey();
        }

        @Override
        public K lower(K element) {
            Objects.requireNonNull(element);
            return map.lowerKey(element);
        }

        @Override
        public K floor(K element) {
            Objects.requireNonNull(element);
            return map.floorKey(element);
        }

        @Override
        public K ceiling(K element) {
            Objects.requireNonNull(element);
            return map.ceilingKey(element);
        }

        @Override
        public K higher(K element) {
            Objects.requireNonNull(element);
            return map.higherKey(element);
        }

        @Override
        public K find(ToIntFunction<? super K> comparison) {
            return map.findKey(comparison);
        }

        @Override
        public int findIndex(ToIntFunction<? super K> comparison) {
            return map.findKeyIndex(comparison);
        }

        @Override
        public int lowerBound(ToIntFunction<? super K> comparison) {
            return map.lowerBound(comparison);
        }

        @Override
        public int upperBound(ToIntFunction<? super K> comparison) {
            return map.upperBound(comparison);
        }

        @Override
        public K lower(ToIntFunction<? super K> comparison) {
            return map.lowerKey(comparison);
        }

        @Override
        public K floor(ToIntFunction<? super K> comparison) {
            return map.floorKey(comparison);
        }

        @Override
        public K ceiling(ToIntFunction<? super K> comparison) {
            return map.ceilingKey(comparison);
        }

        @Override
        public K higher(ToIntFunction<? super K> comparison) {
            return map.higherKey(comparison);
        }

        @Override
        public IndexedSet<K> subSet(int fromIndex, int toIndex) {
            return map.subMap(fromIndex, toIndex).keySet();
        }

        @Override
        public IndexedSet<K> subSet(K fromElement, boolean fromInclusive,
                                    K toElement, boolean toInclusive) {
            return map.subMap(fromElement, fromInclusive,
                    toElement, toInclusive).keySet();
        }

        @Override
        public IndexedSet<K> headSet(K toElement, boolean inclusive) {
            return map.headMap(toElement, inclusive).keySet();
        }

        @Override
        public IndexedSet<K> tailSet(K fromElement, boolean inclusive) {
            return map.tailMap(fromElement, inclusive).keySet();
        }

        @Override
        public IndexedSet<K> subSet(K fromElement, K toElement) {
            return subSet(fromElement, true, toElement, false);
        }

        @Override
        public IndexedSet<K> headSet(K toElement) {
            return headSet(toElement, false);
        }

        @Override
        public IndexedSet<K> tailSet(K fromElement) {
            return tailSet(fromElement, true);
        }

        @Override
        public IndexedSet<K> subSet(ToIntFunction<? super K> fromComparison,
                                    ToIntFunction<? super K> toComparison) {
            return map.subMap(fromComparison, toComparison).keySet();
        }

        @Override
        public IndexedSet<K> headSet(ToIntFunction<? super K> toComparison) {
            return map.headMap(toComparison).keySet();
        }

        @Override
        public IndexedSet<K> tailSet(ToIntFunction<? super K> fromComparison) {
            return map.tailMap(fromComparison).keySet();
        }

        @Override
        public IndexedSet<K> descendingSet() {
            return map.descendingMap().keySet();
        }
    }

    static final class EntrySetView<K extends Comparable<? super K>, V>
            extends MapSetView<Entry<K, V>, K, V> {

        EntrySetView(AbstractIndexedMap<K, V> map, boolean ascending) {
            super(map, ascending);
        }

        @Override
        Entry<K, V> elementAt(int index) {
            return map.entryAt(index);
        }

        @Override
        public Entry<K, V> get(int index) {
            return map.entryAt(index);
        }

        @Override
        public int indexOf(Entry<K, V> element) {
            Objects.requireNonNull(element);
            return map.indexOfKey(element.key());
        }

        @Override
        public Entry<K, V> first() {
            Entry<K, V> first = map.firstEntry();
            if (first == null) {
                throw new NoSuchElementException();
            }
            return first;
        }

        @Override
        public Entry<K, V> last() {
            Entry<K, V> last = map.lastEntry();
            if (last == null) {
                throw new NoSuchElementException();
            }
            return last;
        }

        @Override
        public Entry<K, V> lower(Entry<K, V> element) {
            Objects.requireNonNull(element);
            return map.lowerEntry(element.key());
        }

        @Override
        public Entry<K, V> floor(Entry<K, V> element) {
            Objects.requireNonNull(element);
            return map.floorEntry(element.key());
        }

        @Override
        public Entry<K, V> ceiling(Entry<K, V> element) {
            Objects.requireNonNull(element);
            return map.ceilingEntry(element.key());
        }

        @Override
        public Entry<K, V> higher(Entry<K, V> element) {
            Objects.requireNonNull(element);
            return map.higherEntry(element.key());
        }

        @Override
        public Entry<K, V> find(ToIntFunction<? super Entry<K, V>> comparison) {
            int i = findIndex(comparison);
            return i >= 0 ? get(i) : null;
        }

        @Override
        public int findIndex(ToIntFunction<? super Entry<K, V>> comparison) {
            Objects.requireNonNull(comparison);
            int low = 0, high = size() - 1;
            while (low <= high) {
                int mid = (low + high) >>> 1;
                int order = comparison.applyAsInt(get(mid));
                if (order == 0) {
                    return mid;
                }
                if ((order < 0) == ascending) {
                    low = mid + 1;
                } else {
                    high = mid - 1;
                }
            }
            return ~low;
        }

        @Override
        public int lowerBound(ToIntFunction<? super Entry<K, V>> comparison) {
            int index = findIndex(comparison);
            return index >= 0 ? index : ~index;
        }

        @Override
        public int upperBound(ToIntFunction<? super Entry<K, V>> comparison) {
            int index = findIndex(comparison);
            return index >= 0 ? index + 1 : ~index;
        }

        @Override
        public Entry<K, V> lower(ToIntFunction<? super Entry<K, V>> comparison) {
            int i = lowerBound(comparison) - 1;
            return i >= 0 ? get(i) : null;
        }

        @Override
        public Entry<K, V> floor(ToIntFunction<? super Entry<K, V>> comparison) {
            int i = upperBound(comparison) - 1;
            return i >= 0 ? get(i) : null;
        }

        @Override
        public Entry<K, V> ceiling(ToIntFunction<? super Entry<K, V>> comparison) {
            int i = lowerBound(comparison);
            return i < size() ? get(i) : null;
        }

        @Override
        public Entry<K, V> higher(ToIntFunction<? super Entry<K, V>> comparison) {
            int i = upperBound(comparison);
            return i < size() ? get(i) : null;
        }

        @Override
        public IndexedSet<Entry<K, V>> subSet(int fromIndex, int toIndex) {
            return map.subMap(fromIndex, toIndex).entrySet();
        }

        @Override
        public IndexedSet<Entry<K, V>> subSet(Entry<K, V> fromElement,
                                              boolean fromInclusive,
                                              Entry<K, V> toElement,
                                              boolean toInclusive) {
            return map.subMap(fromElement.key(), fromInclusive,
                    toElement.key(), toInclusive).entrySet();
        }

        @Override
        public IndexedSet<Entry<K, V>> headSet(Entry<K, V> toElement,
                                               boolean inclusive) {
            return map.headMap(toElement.key(), inclusive).entrySet();
        }

        @Override
        public IndexedSet<Entry<K, V>> tailSet(Entry<K, V> fromElement,
                                               boolean inclusive) {
            return map.tailMap(fromElement.key(), inclusive).entrySet();
        }

        @Override
        public IndexedSet<Entry<K, V>> subSet(Entry<K, V> fromElement,
                                              Entry<K, V> toElement) {
            return subSet(fromElement, true, toElement, false);
        }

        @Override
        public IndexedSet<Entry<K, V>> headSet(Entry<K, V> toElement) {
            return headSet(toElement, false);
        }

        @Override
        public IndexedSet<Entry<K, V>> tailSet(Entry<K, V> fromElement) {
            return tailSet(fromElement, true);
        }

        @Override
        public IndexedSet<Entry<K, V>> subSet(
                ToIntFunction<? super Entry<K, V>> fromComparison,
                ToIntFunction<? super Entry<K, V>> toComparison) {
            int from = lowerBound(fromComparison);
            return subSet(from, Math.max(from, lowerBound(toComparison)));
        }

        @Override
        public IndexedSet<Entry<K, V>> headSet(
                ToIntFunction<? super Entry<K, V>> toComparison) {
            return subSet(0, lowerBound(toComparison));
        }

        @Override
        public IndexedSet<Entry<K, V>> tailSet(
                ToIntFunction<? super Entry<K, V>> fromComparison) {
            return subSet(lowerBound(fromComparison), size());
        }

        @Override
        public IndexedSet<Entry<K, V>> descendingSet() {
            return map.descendingMap().entrySet();
        }
    }

    static final class ValuesView<K extends Comparable<? super K>, V>
            extends AbstractList<V> {

        private final AbstractIndexedMap<K, V> map;

        ValuesView(AbstractIndexedMap<K, V> map) {
            this.map = map;
        }

        @Override
        public V get(int index) {
            return map.valueAt(index);
        }

        @Override
        public int size() {
            return map.size();
        }

        @Override
        public Iterator<V> iterator() {
            return ArraySupport.iterator(this::size, this::get, false, null, null);
        }

        @Override
        public Spliterator<V> spliterator() {
            int flags = Spliterator.ORDERED;
            if (map.isFrozen()) {
                flags |= Spliterator.IMMUTABLE;
            }
            return Spliterators.spliterator(iterator(), size(), flags);
        }
    }
}

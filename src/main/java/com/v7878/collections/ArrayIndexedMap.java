package com.v7878.collections;

import com.v7878.dex.util.EmptyArrays;
import com.v7878.dex.util.HashUtils;

import java.util.Arrays;
import java.util.Iterator;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.ToIntFunction;

/**
 * The {@link IndexedMap} implementation.
 * <p>
 * A mutation invalidates every index: the surviving pairs shift. A
 * frozen map never mutates again, and the windows of
 * {@link #subMap(int, int)} share its content with no copying.
 */
public final class ArrayIndexedMap<K extends Comparable<? super K>, V>
        implements IndexedMap<K, V> {
    private Object[] keys;
    private Object[] values;
    private final int offset;
    private int size;
    private boolean ro;
    private transient int hash = HashUtils.NO_HASH;

    public ArrayIndexedMap() {
        this(0);
    }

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
        this.ro = false;
    }

    /**
     * Always a writable copy of {@code other}'s window.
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
        this.ro = false;
    }

    // Every window shares a frozen parent's arrays, so a non-zero
    // offset always implies ro
    ArrayIndexedMap(Object[] keys, Object[] values, int offset, int size,
                    boolean ro) {
        this.keys = keys;
        this.values = values;
        this.offset = offset;
        this.size = size;
        this.ro = ro;
    }

    private static final ArrayIndexedMap<?, ?> EMPTY = new ArrayIndexedMap<>(
            EmptyArrays.OBJECT, EmptyArrays.OBJECT, 0, 0, true);

    @SuppressWarnings("unchecked")
    static <K extends Comparable<? super K>, V> ArrayIndexedMap<K, V> empty() {
        return (ArrayIndexedMap<K, V>) EMPTY;
    }

    @Override
    public ArrayIndexedMap<K, V> duplicate() {
        return ro ? this : new ArrayIndexedMap<>(this);
    }

    @Override
    public ArrayIndexedMap<K, V> freeze() {
        if (ro) {
            return this;
        }
        trimToSize();
        ro = true;
        return this;
    }

    private void checkWritable() {
        if (ro) {
            throw new UnsupportedOperationException();
        }
    }

    public void ensureCapacity(int minCapacity) {
        checkWritable();
        if (keys.length - offset < minCapacity) {
            keys = Arrays.copyOf(keys, offset + minCapacity);
            values = Arrays.copyOf(values, offset + minCapacity);
        }
    }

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
    private K keyElementAt(int index) {
        return (K) keys[offset + index];
    }

    @SuppressWarnings("unchecked")
    private V valueElementAt(int index) {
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
    public boolean isEmpty() {
        return size == 0;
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
        Objects.requireNonNull(key);
        return indexOfKey(key) >= 0;
    }

    @Override
    public boolean containsKeyExactly(K key) {
        Objects.requireNonNull(key);
        int i = indexOfKey(key);
        return i >= 0 && Objects.equals(keyElementAt(i), key);
    }

    @Override
    public V get(K key) {
        Objects.requireNonNull(key);
        int i = indexOfKey(key);
        return i >= 0 ? valueElementAt(i) : null;
    }

    @Override
    public V getOrDefault(K key, V defaultValue) {
        Objects.requireNonNull(key);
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
        keys = ArraySupport.insert(keys, offset + size, offset + index, key);
        values = ArraySupport.insert(values, offset + size, offset + index,
                value);
        size++;
    }

    private void removeAtRaw(int index) {
        int from = offset + index + 1;
        int end = offset + size;
        if (from < end) {
            System.arraycopy(keys, from, keys, offset + index, end - from);
            System.arraycopy(values, from, values, offset + index, end - from);
        }
        size--;
    }

    @Override
    public V put(K key, V value) {
        checkWritable();
        Objects.requireNonNull(key);
        int i = indexOfKey(key);
        if (i >= 0) {
            return setValueAtRaw(i, value);
        }
        insertAt(~i, key, value);
        return null;
    }

    @SuppressWarnings("unchecked")
    private V setValueAtRaw(int index, V value) {
        var out = (V) values[offset + index];
        values[offset + index] = value;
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
        Objects.requireNonNull(key);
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
        Objects.requireNonNull(key);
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
        Objects.requireNonNull(key);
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
        V newValue = mappingFunction.apply(key);
        if (newValue != null) {
            insertAt(~i, key, newValue);
        }
        return newValue;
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
        V newValue = remappingFunction.apply(key, valueElementAt(i));
        if (newValue == null) {
            removeAtRaw(i);
        } else {
            setValueAtRaw(i, newValue);
        }
        return newValue;
    }

    @Override
    public V compute(K key,
                     BiFunction<? super K, ? super V, ? extends V> remappingFunction) {
        checkWritable();
        Objects.requireNonNull(key);
        Objects.requireNonNull(remappingFunction);
        int i = indexOfKey(key);
        V oldValue = i >= 0 ? valueElementAt(i) : null;
        V newValue = remappingFunction.apply(key, oldValue);
        if (newValue == null) {
            if (i >= 0) {
                removeAtRaw(i);
            }
        } else if (i >= 0) {
            setValueAtRaw(i, newValue);
        } else {
            insertAt(~i, key, newValue);
        }
        return newValue;
    }

    @Override
    public V merge(K key, V value,
                   BiFunction<? super V, ? super V, ? extends V> remappingFunction) {
        checkWritable();
        Objects.requireNonNull(key);
        Objects.requireNonNull(value);
        Objects.requireNonNull(remappingFunction);
        int i = indexOfKey(key);
        V newValue;
        if (i < 0) {
            newValue = value;
        } else {
            newValue = remappingFunction.apply(valueElementAt(i), value);
        }
        if (newValue == null) {
            removeAtRaw(i);
        } else if (i >= 0) {
            setValueAtRaw(i, newValue);
        } else {
            insertAt(~i, key, newValue);
        }
        return newValue;
    }

    @Override
    public V remove(K key) {
        checkWritable();
        Objects.requireNonNull(key);
        int i = indexOfKey(key);
        if (i < 0) {
            return null;
        }
        var out = valueElementAt(i);
        removeAtRaw(i);
        return out;
    }

    @Override
    public boolean remove(K key, V value) {
        Objects.requireNonNull(key);
        int i = indexOfKey(key);
        if (i < 0 || !Objects.equals(valueElementAt(i), value)) {
            return false;
        }
        checkWritable();
        removeAtRaw(i);
        return true;
    }

    @Override
    public V removeExactly(K key) {
        checkWritable();
        Objects.requireNonNull(key);
        int i = indexOfKey(key);
        if (i < 0 || !Objects.equals(keyElementAt(i), key)) {
            return null;
        }
        var out = valueElementAt(i);
        removeAtRaw(i);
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
        int lo = fromInclusive ? lowerBound(fromComparison)
                : upperBound(fromComparison);
        int hi = toInclusive ? upperBound(toComparison)
                : lowerBound(toComparison);
        return lo < hi && removeAtRange(lo, hi);
    }

    /**
     * The shared removeAll/retainAll walk: the sorted argument orders and
     * this map's window are walked in lockstep and the window compacted
     * in place, keeping the pairs whose key order occurs in the argument
     * exactly when {@code keep} is set.
     */
    private boolean bulkFilter(Iterable<?> elements, boolean keep) {
        checkWritable();
        Object[] orders = ArrayIndexedSet.sortedOrdersOf(elements);
        int w = 0, j = 0;
        boolean modified = false;
        for (int i = 0; i < size; i++) {
            K key = keyElementAt(i);
            while (j < orders.length && ArrayIndexedSet.compareKeys(orders[j], key) < 0) {
                j++;
            }
            boolean match = j < orders.length
                    && ArrayIndexedSet.compareKeys(orders[j], key) == 0;
            if (match != keep) {
                modified = true;
            } else {
                keys[offset + w] = keys[offset + i];
                values[offset + w] = values[offset + i];
                w++;
            }
        }
        size = w;
        return modified;
    }

    @Override
    public V removeAt(int index) {
        checkWritable();
        Objects.checkIndex(index, size);
        var out = valueElementAt(index);
        removeAtRaw(index);
        return out;
    }

    @Override
    public boolean removeAtRange(int fromIndex, int toIndex) {
        checkWritable();
        Objects.checkFromToIndex(fromIndex, toIndex, size);
        if (toIndex <= fromIndex) {
            return false;
        }
        if (toIndex < size) {
            // The roles are swapped on purpose: 'toIndex' is the source and
            // 'fromIndex' the destination of this copy
            int count = size - toIndex;
            System.arraycopy(keys, offset + toIndex, keys, offset + fromIndex,
                    count);
            System.arraycopy(values, offset + toIndex, values,
                    offset + fromIndex, count);
        }
        size -= toIndex - fromIndex;
        return true;
    }

    @Override
    public void clear() {
        checkWritable();
        size = 0;
    }

    @Override
    public Entry<K, V> pollFirstEntry() {
        checkWritable();
        if (size == 0) {
            return null;
        }
        var out = entryAt(0);
        removeAtRaw(0);
        return out;
    }

    @Override
    public Entry<K, V> pollLastEntry() {
        checkWritable();
        if (size == 0) {
            return null;
        }
        var out = entryAt(size - 1);
        removeAtRaw(size - 1);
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
        Objects.requireNonNull(key);
        int i = indexOfKey(key);
        i = i >= 0 ? i - 1 : ~i - 1;
        return i >= 0 ? entryAt(i) : null;
    }

    @Override
    public Entry<K, V> floorEntry(K key) {
        Objects.requireNonNull(key);
        int i = indexOfKey(key);
        i = i >= 0 ? i : ~i - 1;
        return i >= 0 ? entryAt(i) : null;
    }

    @Override
    public Entry<K, V> ceilingEntry(K key) {
        Objects.requireNonNull(key);
        int i = indexOfKey(key);
        i = i >= 0 ? i : ~i;
        return i < size ? entryAt(i) : null;
    }

    @Override
    public Entry<K, V> higherEntry(K key) {
        Objects.requireNonNull(key);
        int i = indexOfKey(key);
        i = i >= 0 ? i + 1 : ~i;
        return i < size ? entryAt(i) : null;
    }

    @Override
    public K lowerKey(K key) {
        Objects.requireNonNull(key);
        int i = indexOfKey(key);
        i = i >= 0 ? i - 1 : ~i - 1;
        return i >= 0 ? keyElementAt(i) : null;
    }

    @Override
    public K floorKey(K key) {
        Objects.requireNonNull(key);
        int i = indexOfKey(key);
        i = i >= 0 ? i : ~i - 1;
        return i >= 0 ? keyElementAt(i) : null;
    }

    @Override
    public K ceilingKey(K key) {
        Objects.requireNonNull(key);
        int i = indexOfKey(key);
        i = i >= 0 ? i : ~i;
        return i < size ? keyElementAt(i) : null;
    }

    @Override
    public K higherKey(K key) {
        Objects.requireNonNull(key);
        int i = indexOfKey(key);
        i = i >= 0 ? i + 1 : ~i;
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
        if (ro) {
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
            throw new IllegalArgumentException("fromKey > toKey");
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
        return new Iterator<>() {
            int cursor;       // Index of next element to return
            int lastRet = -1; // Index of last element returned; -1 if no such

            @Override
            public boolean hasNext() {
                return cursor < size;
            }

            @Override
            public Entry<K, V> next() {
                int i = cursor;
                if (i >= size) {
                    throw new NoSuchElementException();
                }
                cursor = i + 1;
                return entryAt(lastRet = i);
            }

            @Override
            public void remove() {
                checkWritable();
                int i = lastRet;
                if (i < 0) {
                    throw new IllegalStateException();
                }
                removeAt(i);
                cursor = i;
                lastRet = -1;
            }
        };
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
        return new Iterator<>() {
            int cursor = size; // Index of the next element, going down
            int lastRet = -1;

            @Override
            public boolean hasNext() {
                return cursor > 0;
            }

            @Override
            public Entry<K, V> next() {
                int i = cursor - 1;
                if (i < 0) {
                    throw new NoSuchElementException();
                }
                cursor = i;
                return entryAt(lastRet = i);
            }

            @Override
            public void remove() {
                checkWritable();
                int i = lastRet;
                if (i < 0) {
                    throw new IllegalStateException();
                }
                removeAt(i);
                cursor = i;
                lastRet = -1;
            }
        };
    }

    @Override
    public Iterator<K> keyIterator() {
        return new Iterator<>() {
            int cursor;       // Index of next element to return
            int lastRet = -1; // Index of last element returned; -1 if no such

            @Override
            public boolean hasNext() {
                return cursor < size;
            }

            @Override
            public K next() {
                int i = cursor;
                if (i >= size) {
                    throw new NoSuchElementException();
                }
                cursor = i + 1;
                return keyElementAt(lastRet = i);
            }

            @Override
            public void remove() {
                checkWritable();
                int i = lastRet;
                if (i < 0) {
                    throw new IllegalStateException();
                }
                removeAt(i);
                cursor = i;
                lastRet = -1;
            }
        };
    }

    @Override
    public Iterator<K> descendingKeyIterator() {
        return new Iterator<>() {
            int cursor = size; // Index of the next element, going down
            int lastRet = -1;

            @Override
            public boolean hasNext() {
                return cursor > 0;
            }

            @Override
            public K next() {
                int i = cursor - 1;
                if (i < 0) {
                    throw new NoSuchElementException();
                }
                cursor = i;
                return keyElementAt(lastRet = i);
            }

            @Override
            public void remove() {
                checkWritable();
                int i = lastRet;
                if (i < 0) {
                    throw new IllegalStateException();
                }
                removeAt(i);
                cursor = i;
                lastRet = -1;
            }
        };
    }

    @Override
    public Iterator<V> valueIterator() {
        return new Iterator<>() {
            int cursor;       // Index of next element to return
            int lastRet = -1; // Index of last element returned; -1 if no such

            @Override
            public boolean hasNext() {
                return cursor < size;
            }

            @Override
            public V next() {
                int i = cursor;
                if (i >= size) {
                    throw new NoSuchElementException();
                }
                cursor = i + 1;
                return valueElementAt(lastRet = i);
            }

            @Override
            public void remove() {
                checkWritable();
                int i = lastRet;
                if (i < 0) {
                    throw new IllegalStateException();
                }
                removeAt(i);
                cursor = i;
                lastRet = -1;
            }
        };
    }

    @Override
    public IndexedMap<K, V> descendingMap() {
        return new DescendingMapView<>(this);
    }

    @Override
    public int hashCode() {
        int h = hash;
        if (h == HashUtils.NO_HASH) {
            h = HashUtils.replaceZero(computeHashCode());
        }
        if (ro) hash = h;
        return h;
    }

    private int computeHashCode() {
        int h = 1;
        for (int i = 0; i < size; i++) {
            var key = keys[offset + i];
            var value = values[offset + i];
            h = 31 * h + Objects.hashCode(key);
            h = 31 * h + Objects.hashCode(value);
        }
        return h;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof ArrayIndexedMap<?, ?> other)) {
            return false;
        }
        if (size != other.size) {
            return false;
        }
        for (int i = 0; i < size; i++) {
            if (!Objects.equals(keyElementAt(i), other.keyElementAt(i))
                    || !Objects.equals(valueElementAt(i), other.valueElementAt(i))) {
                return false;
            }
        }
        return true;
    }

    @Override
    public String toString() {
        if (size == 0) {
            return "{}";
        }
        var buffer = new StringBuilder(size * 10);
        buffer.append('{');
        for (int i = 0; i < size; i++) {
            if (i > 0) {
                buffer.append(", ");
            }
            buffer.append(keyElementAt(i)).append('=').append(valueElementAt(i));
        }
        return buffer.append('}').toString();
    }

    /**
     * The backing map presented in reverse: every operation delegates
     * with the bounds, the indices and the navigation directions
     * swapped.
     */
    static final class DescendingMapView<K extends Comparable<? super K>, V>
            implements IndexedMap<K, V> {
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
        public boolean isEmpty() {
            return map.isEmpty();
        }

        @Override
        public IndexedMap<K, V> freeze() {
            map.freeze();
            return this;
        }

        @Override
        public IndexedMap<K, V> duplicate() {
            return map.duplicate().descendingMap();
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
            return map.removeRange(fromKey, toKey);
        }

        @Override
        public boolean removeRange(K fromKey, boolean fromInclusive,
                                   K toKey, boolean toInclusive) {
            return map.removeRange(fromKey, fromInclusive, toKey, toInclusive);
        }

        @Override
        public boolean removeRange(ToIntFunction<? super K> fromComparison,
                                   ToIntFunction<? super K> toComparison) {
            return map.removeRange(fromComparison, toComparison);
        }

        @Override
        public boolean removeRange(ToIntFunction<? super K> fromComparison,
                                   boolean fromInclusive,
                                   ToIntFunction<? super K> toComparison,
                                   boolean toInclusive) {
            return map.removeRange(fromComparison, fromInclusive,
                    toComparison, toInclusive);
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
            return map.subMap(fromComparison, toComparison).descendingMap();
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
            var entries = map.descendingEntryIterator();
            return new Iterator<>() {
                @Override
                public boolean hasNext() {
                    return entries.hasNext();
                }

                @Override
                public V next() {
                    return entries.next().value();
                }
            };
        }

        @Override
        public IndexedMap<K, V> descendingMap() {
            return map;
        }
    }
}
package com.v7878.collections;

import com.v7878.dex.util.EmptyArrays;
import com.v7878.dex.util.HashUtils;

import java.util.Arrays;
import java.util.ConcurrentModificationException;
import java.util.Iterator;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.function.IntFunction;
import java.util.function.LongFunction;
import java.util.stream.LongStream;

/**
 * A map ordered by ascending signed {@code long} keys. Indices start at zero;
 * inserting or removing a key shifts the indices of larger keys.
 * <p>
 * Values may be {@code null}. Such a mapping counts as present. Use
 * {@link #contains(long)} to distinguish it from a missing key.
 *
 * @param <E> the value type
 */
public final class LongMap<E> implements Iterable<LongMap.Entry<E>> {
    private static final Object DELETED = new Object();

    private boolean garbage;
    private boolean ro;
    private long[] keys;
    private Object[] values;
    private int size;
    private transient int hash = HashUtils.NO_HASH;

    /**
     * Creates an empty writable map.
     */
    public LongMap() {
        this(0);
    }

    /**
     * Creates an empty map with the requested capacity. Nonpositive capacities mean zero.
     */
    public LongMap(int capacity) {
        this.keys = capacity <= 0 ? EmptyArrays.LONG : new long[capacity];
        this.values = capacity <= 0 ? EmptyArrays.OBJECT : new Object[capacity];
        this.size = 0;
        this.garbage = false;
        this.ro = false;
    }

    /**
     * Creates a writable copy of the mappings, sharing the value references.
     */
    public LongMap(LongMap<E> other) {
        this(other.size());
        size = other.size;
        System.arraycopy(other.keys, 0, keys, 0, size);
        System.arraycopy(other.values, 0, values, 0, size);
    }

    private static final LongMap<Object> EMPTY = new LongMap<>().freeze();

    /**
     * Returns the shared frozen empty map.
     */
    @SuppressWarnings("unchecked")
    public static <T> LongMap<T> empty() {
        return (LongMap<T>) EMPTY;
    }

    /**
     * A frozen map returns itself; a mutable map returns a writable copy.
     */
    public LongMap<E> duplicate() {
        return ro ? this : new LongMap<>(this);
    }

    /**
     * Permanently freezes the mappings and returns this map. Repeated calls return
     * this map. The values themselves are not frozen; their equality and hash codes
     * must remain stable after freezing.
     * <p>
     * Mutators, including capacity changes and iterator removal, then throw
     * {@link UnsupportedOperationException}. The conditional operations
     * {@code replace}, {@code putIfAbsent} and {@code computeIfAbsent} still
     * succeed when no write is required.
     */
    public LongMap<E> freeze() {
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

    /**
     * Reserves space for at least {@code min_capacity} mappings without changing the size.
     */
    public void ensureCapacity(int min_capacity) {
        checkWritable();
        if (min_capacity > keys.length) {
            keys = Arrays.copyOf(keys, min_capacity);
            values = Arrays.copyOf(values, min_capacity);
        }
    }

    private int indexOfKeyRaw(long key) {
        return ArraySupport.binarySearch(keys, 0, size, key);
    }

    /**
     * Returns the key index or the bitwise complement of its insertion point.
     */
    public int indexOfKey(long key) {
        gcIfNeeded();
        return indexOfKeyRaw(key);
    }

    /**
     * Returns whether the key has a mapping.
     */
    public boolean contains(long key) {
        int i = indexOfKeyRaw(key);
        return i >= 0 && values[i] != DELETED;
    }

    /**
     * Returns the mapped value or {@code null} if absent.
     */
    public E get(long key) {
        return get(key, null);
    }

    /**
     * Returns the mapped value, using {@code valueIfKeyNotFound} only for an absent key.
     */
    @SuppressWarnings("unchecked")
    public E get(long key, E valueIfKeyNotFound) {
        int i = indexOfKeyRaw(key);
        return i < 0 || values[i] == DELETED ? valueIfKeyNotFound : (E) values[i];
    }

    /**
     * Removes the mapping and returns its previous value, or {@code null} if absent.
     */
    @SuppressWarnings("unchecked")
    public E remove(long key) {
        checkWritable();
        int i = indexOfKeyRaw(key);
        if (i >= 0) {
            Object last = values[i];
            if (last != DELETED) {
                values[i] = DELETED;
                garbage = true;
                return (E) last;
            }
        }
        return null;
    }

    /**
     * Removes the mapping at the given index and returns its value.
     *
     * @throws IndexOutOfBoundsException if the index is outside {@code [0, size())}
     */
    @SuppressWarnings("unchecked")
    public E removeAt(int index) {
        checkWritable();
        Objects.checkIndex(index, size());
        Object last = values[index];
        values[index] = DELETED;
        garbage = true;
        return (E) last;
    }

    /**
     * Removes every entry with a key in {@code [from_key, to_key)}.
     * An empty or inverted range removes nothing.
     *
     * @return {@code true} if at least one entry was removed
     */
    public boolean removeRange(long from_key, long to_key) {
        checkWritable();
        if (to_key <= from_key) {
            return false;
        }
        // each search result is the first index of a key >= the bound
        int from = indexOfKeyRaw(from_key);
        from = from >= 0 ? from : ~from;
        int to = indexOfKeyRaw(to_key);
        to = to >= 0 ? to : ~to;
        boolean changed = false;
        for (int i = from; i < to; i++) {
            if (values[i] != DELETED) {
                values[i] = DELETED;
                changed = true;
            }
        }
        if (changed) {
            garbage = true;
        }
        return changed;
    }

    /**
     * Removes the mappings at indices in {@code [from_index, to_index)}.
     *
     * @return whether the range was nonempty
     * @throws IndexOutOfBoundsException unless {@code 0 <= from_index <= to_index <= size()}
     */
    public boolean removeAtRange(int from_index, int to_index) {
        checkWritable();
        Objects.checkFromToIndex(from_index, to_index, size());
        if (to_index <= from_index) {
            return false;
        }
        Arrays.fill(values, from_index, to_index, DELETED);
        garbage = true;
        return true;
    }

    private void gc() {
        int count = size;
        int new_size = 0;
        for (int i = 0; i < count; i++) {
            Object tmp = values[i];
            if (tmp != DELETED) {
                if (i != new_size) {
                    keys[new_size] = keys[i];
                    values[new_size] = tmp;
                    values[i] = null;
                }
                new_size++;
            }
        }
        size = new_size;
        garbage = false;
    }

    private void gcIfNeeded() {
        if (garbage) {
            gc();
        }
    }

    /**
     * Associates the value with the key and returns the previous value, or {@code null} if absent.
     */
    @SuppressWarnings("unchecked")
    public E put(long key, E value) {
        checkWritable();
        int i = indexOfKeyRaw(key);
        if (i >= 0) {
            Object last = values[i];
            values[i] = value;
            return last == DELETED ? null : (E) last;
        }
        insertAbsent(key, value, ~i);
        return null;
    }

    private void insertAbsent(long key, E value, int index) {
        if (index < size && values[index] == DELETED) {
            keys[index] = key;
            values[index] = value;
            return;
        }
        if (garbage && size == keys.length) {
            gc();
            index = ~indexOfKeyRaw(key);
        }
        keys = ArraySupport.insert(keys, size, index, key);
        values = ArraySupport.insert(values, size, index, value);
        size++;
    }

    /**
     * Equivalent to {@link #put(long, Object)}, optimized for increasing keys.
     */
    public E append(long key, E value) {
        checkWritable();
        if (size != 0 && key <= keys[size - 1]) {
            return put(key, value);
        }
        if (garbage && size >= keys.length) {
            gc();
        }
        keys = ArraySupport.insert(keys, size, size, key);
        values = ArraySupport.insert(values, size, size, value);
        size++;
        return null;
    }

    /**
     * Copies all mappings from {@code other}, replacing any values for matching keys.
     */
    @SuppressWarnings("unchecked")
    public void putAll(LongMap<? extends E> other) {
        checkWritable();
        if (other == this) {
            return;
        }
        int length = other.size();
        if (length == 0) {
            return;
        }
        ensureCapacity(size() + length);
        for (int i = 0; i < length; i++) {
            append(other.keys[i], (E) other.values[i]);
        }
    }

    /**
     * Replaces the value only if the key is present. Returns the previous value,
     * or {@code null} if absent.
     */
    @SuppressWarnings("unchecked")
    public E replace(long key, E value) {
        int i = indexOfKeyRaw(key);
        if (i >= 0) {
            Object last = values[i];
            if (last != DELETED) {
                checkWritable();
                values[i] = value;
                return (E) last;
            }
        }
        return null;
    }

    /**
     * Inserts the value only if the key is absent. Returns the existing value,
     * or {@code null} if a mapping was inserted.
     */
    @SuppressWarnings("unchecked")
    public E putIfAbsent(long key, E value) {
        int i = indexOfKeyRaw(key);
        if (i >= 0) {
            Object last = values[i];
            if (last == DELETED) {
                checkWritable();
                values[i] = value;
                return null;
            }
            return (E) last;
        }
        checkWritable();
        insertAbsent(key, value, ~i);
        return null;
    }

    /**
     * Returns the existing value if present. Otherwise calls the mapper once,
     * stores its result (including {@code null}) and returns it. A frozen map
     * rejects a missing key before calling the mapper.
     * <p>
     * The mapper may read this map but must not modify it.
     */
    @SuppressWarnings("unchecked")
    public E computeIfAbsent(long key, LongFunction<? extends E> mapper) {
        int i = indexOfKeyRaw(key);
        if (i >= 0 && values[i] != DELETED) {
            return (E) values[i];
        }
        checkWritable();
        E value = mapper.apply(key);
        // Even a read by the mapper can compact the map and change indices.
        put(key, value);
        return value;
    }

    /**
     * Returns the number of mappings.
     */
    public int size() {
        gcIfNeeded();
        return size;
    }

    /**
     * Returns whether the map has no mappings.
     */
    public boolean isEmpty() {
        return size() == 0;
    }

    private void checkNotEmpty() {
        if (size() == 0) {
            throw new NoSuchElementException();
        }
    }

    /**
     * Returns the key at the given index.
     *
     * @throws IndexOutOfBoundsException if the index is outside {@code [0, size())}
     */
    public long keyAt(int index) {
        Objects.checkIndex(index, size());
        return keys[index];
    }

    /**
     * Returns the smallest key.
     *
     * @throws NoSuchElementException if empty
     */
    public long firstKey() {
        checkNotEmpty();
        return keyAt(0);
    }

    /**
     * Returns the largest key.
     *
     * @throws NoSuchElementException if empty
     */
    public long lastKey() {
        checkNotEmpty();
        return keyAt(size() - 1);
    }

    /**
     * Returns an independent array of the keys in ascending order.
     */
    public long[] keysArray() {
        int size = size();
        return Arrays.copyOf(keys, size);
    }

    /**
     * Returns a live, read-only view of the keys without copying them.
     * Its iterator follows the current indices and does not support removal.
     * Use {@link #keysSet()} for a writable snapshot.
     */
    public LongSetView keySet() {
        return new KeySet();
    }

    final class KeySet implements LongSetView {
        @Override
        public int size() {
            return LongMap.this.size();
        }

        @Override
        public int indexOf(long value) {
            return indexOfKey(value);
        }

        @Override
        public boolean contains(long value) {
            return LongMap.this.contains(value);
        }

        @Override
        public long at(int index) {
            return keyAt(index);
        }

        @Override
        public long first() {
            return firstKey();
        }

        @Override
        public long last() {
            return lastKey();
        }

        @Override
        public long[] toArray() {
            return keysArray();
        }

        @Override
        public LongStream stream() {
            return Arrays.stream(keys, 0, size());
        }

        @Override
        public LongSet duplicate() {
            return keysSet();
        }

        @Override
        public boolean equals(Object obj) {
            return this == obj || obj instanceof LongSetView other && contentEquals(other);
        }

        @Override
        public int hashCode() {
            return HashUtils.replaceZero(computeHashCode());
        }

        @Override
        public String toString() {
            return LongSet.format(this);
        }
    }

    /**
     * Returns an independent writable copy of the keys, even when this map is frozen.
     */
    public LongSet keysSet() {
        return new LongSet(keySet());
    }

    /**
     * Returns the value at the given index.
     *
     * @throws IndexOutOfBoundsException if the index is outside {@code [0, size())}
     */
    @SuppressWarnings("unchecked")
    public E valueAt(int index) {
        Objects.checkIndex(index, size());
        return (E) values[index];
    }

    /**
     * Returns the value for the smallest key.
     *
     * @throws NoSuchElementException if empty
     */
    public E firstValue() {
        checkNotEmpty();
        return valueAt(0);
    }

    /**
     * Returns the value for the largest key.
     *
     * @throws NoSuchElementException if empty
     */
    public E lastValue() {
        checkNotEmpty();
        return valueAt(size() - 1);
    }

    /**
     * Replaces the value at the given index and returns its previous value.
     *
     * @throws IndexOutOfBoundsException if the index is outside {@code [0, size())}
     */
    @SuppressWarnings("unchecked")
    public E setValueAt(int index, E value) {
        checkWritable();
        Objects.checkIndex(index, size());
        Object last = values[index];
        values[index] = value;
        return (E) last;
    }

    /**
     * Calls the factory with the size and fills the returned array in key order.
     * Any extra slots are left untouched. The factory must not modify the map.
     *
     * @throws IndexOutOfBoundsException       if the array is too short
     * @throws ArrayStoreException             if a value cannot be stored in the array
     * @throws ConcurrentModificationException if the size changed during the factory call
     */
    @SuppressWarnings("SuspiciousSystemArraycopy")
    public <T> T[] valuesArray(IntFunction<T[]> factory) {
        int length = size();
        T[] array = factory.apply(length);
        if (size() != length) {
            throw new ConcurrentModificationException();
        }
        System.arraycopy(values, 0, array, 0, length);
        return array;
    }

    /**
     * Returns a new array of the values in ascending key order.
     */
    public Object[] valuesArray() {
        return valuesArray(Object[]::new);
    }

    /**
     * A snapshot of one mapping. The value reference may be {@code null}.
     */
    public record Entry<T>(long key, T value) {
    }

    /**
     * Returns the entry at the given index.
     *
     * @throws IndexOutOfBoundsException if the index is outside {@code [0, size())}
     */
    @SuppressWarnings("unchecked")
    public Entry<E> entryAt(int index) {
        Objects.checkIndex(index, size());
        return new Entry<>(keys[index], (E) values[index]);
    }

    /**
     * Returns the entry for the smallest key.
     *
     * @throws NoSuchElementException if empty
     */
    public Entry<E> firstEntry() {
        checkNotEmpty();
        return entryAt(0);
    }

    /**
     * Returns the entry for the largest key.
     *
     * @throws NoSuchElementException if empty
     */
    public Entry<E> lastEntry() {
        checkNotEmpty();
        return entryAt(size() - 1);
    }

    /**
     * Returns the first index whose value is identical to {@code value} by {@code ==},
     * or {@code -1} if absent.
     */
    public int indexOfValue(E value) {
        gcIfNeeded();
        for (int i = 0; i < size; i++) {
            if (values[i] == value) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Returns the first index matching {@code value} by {@link Objects#equals(Object, Object)},
     * or {@code -1} if absent.
     */
    public int indexOfValueByValue(E value) {
        gcIfNeeded();
        for (int i = 0; i < size; i++) {
            if (Objects.equals(values[i], value)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Removes all mappings.
     */
    public void clear() {
        checkWritable();
        Arrays.fill(values, 0, size, null);
        size = 0;
        garbage = false;
    }

    @Override
    public String toString() {
        int length = size();
        if (length <= 0) {
            return "{}";
        }
        StringBuilder buffer = new StringBuilder(length * 28);
        buffer.append('{');
        for (int i = 0; i < length; i++) {
            if (i > 0) {
                buffer.append(", ");
            }
            long key = keys[i];
            buffer.append(key);
            buffer.append('=');
            Object value = values[i];
            if (value != this) {
                buffer.append(value);
            } else {
                buffer.append("(this)");
            }
        }
        buffer.append('}');
        return buffer.toString();
    }

    /**
     * Returns whether the other map is non-null and has the same keys with equal values.
     */
    public boolean contentEquals(LongMap<?> other) {
        if (other == null) {
            return false;
        }
        int length = size();
        if (length != other.size()) {
            return false;
        }
        for (int index = 0; index < length; index++) {
            if (keys[index] != other.keys[index] ||
                    !Objects.equals(values[index], other.values[index])) {
                return false;
            }
        }
        return true;
    }

    /**
     * Returns whether the argument is a {@code LongMap} matching this map by
     * {@link #contentEquals(LongMap)}.
     */
    @Override
    public boolean equals(Object obj) {
        if (this == obj) return true;
        return obj instanceof LongMap<?> other
                && contentEquals(other);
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

    /**
     * Starting with one, folds the key hash and then the value hash of each
     * mapping in key order using {@code h = 31 * h + hash}. A null value
     * contributes zero. If the result is zero, {@code hashCode()} returns
     * a fixed nonzero substitute.
     */
    public int computeHashCode() {
        int h = 1;
        int length = size();
        for (int i = 0; i < length; i++) {
            var key = keys[i];
            var value = values[i];
            h = 31 * h + Long.hashCode(key);
            h = 31 * h + Objects.hashCode(value);
        }
        return h;
    }

    /**
     * Discards spare capacity and returns whether the capacity decreased.
     */
    public boolean trimToSize() {
        checkWritable();
        int length = size();
        if (keys.length > length) {
            keys = Arrays.copyOf(keys, length);
            values = Arrays.copyOf(values, length);
            return true;
        }
        return false;
    }

    /**
     * Traverses entry snapshots by ascending index. Changes before the cursor
     * can skip or repeat mappings. On a writable map, removal is supported
     * once per successful {@code next()} call.
     */
    @Override
    public Iterator<Entry<E>> iterator() {
        return new Iterator<>() {
            int cursor;       // Index of next element to return
            int lastRet = -1; // Index of last element returned; -1 if no such

            public boolean hasNext() {
                return cursor < size();
            }

            @SuppressWarnings("unchecked")
            public Entry<E> next() {
                int i = cursor;
                if (i >= size())
                    throw new NoSuchElementException();
                cursor = i + 1;
                lastRet = i;
                return new Entry<>(keys[i], (E) values[i]);
            }

            public void remove() {
                checkWritable();
                int i = lastRet;
                if (i < 0)
                    throw new IllegalStateException();
                removeAt(i);
                cursor = i;
                lastRet = -1;
            }
        };
    }
}

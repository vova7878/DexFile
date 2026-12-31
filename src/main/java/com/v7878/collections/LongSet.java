package com.v7878.collections;

import com.v7878.dex.util.EmptyArrays;
import com.v7878.dex.util.HashUtils;

import java.util.Arrays;
import java.util.Iterator;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.stream.LongStream;

/**
 * A writable {@link LongSetView} with zero-based indices. Inserting or removing
 * an element shifts the indices of all larger elements.
 */
public final class LongSet implements LongSetView {
    private boolean ro;
    private long[] array;
    private int size;
    private transient int hash = HashUtils.NO_HASH;

    /**
     * Creates an empty writable set.
     */
    public LongSet() {
        this(0);
    }

    /**
     * Creates an empty set with the requested capacity. Nonpositive capacities mean zero.
     */
    public LongSet(int initialCapacity) {
        this.array = initialCapacity <= 0 ? EmptyArrays.LONG : new long[initialCapacity];
        this.size = 0;
        this.ro = false;
    }

    /**
     * Creates an independent writable copy of the current values.
     */
    public LongSet(LongSet other) {
        this((LongSetView) other);
    }

    /**
     * Creates an independent writable copy of the current values.
     */
    public LongSet(LongSetView other) {
        this.array = other.toArray();
        this.size = array.length;
        this.ro = false;
    }

    private static final LongSet EMPTY = new LongSet().freeze();

    /**
     * Returns the shared frozen empty set.
     */
    public static LongSet empty() {
        return EMPTY;
    }

    /**
     * A frozen set returns itself; a mutable set returns a writable copy.
     */
    @Override
    public LongSet duplicate() {
        return ro ? this : new LongSet(this);
    }

    /**
     * Permanently freezes this set and returns it. Repeated calls return the same set.
     * All mutators, including capacity changes and iterator removal, then throw
     * {@link UnsupportedOperationException}, even if they would have no effect.
     */
    public LongSet freeze() {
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
     * Reserves space for at least {@code minCapacity} values without changing the size.
     */
    public void ensureCapacity(int minCapacity) {
        checkWritable();
        if (minCapacity > array.length) {
            array = Arrays.copyOf(array, minCapacity);
        }
    }

    @Override
    public int indexOf(long value) {
        return ArraySupport.binarySearch(array, 0, size, value);
    }

    @Override
    public boolean contains(long value) {
        return indexOf(value) >= 0;
    }

    private int lowerBound(long value) {
        int index = indexOf(value);
        return index >= 0 ? index : ~index;
    }

    private boolean removeSlice(int from, int to) {
        if (from == to) {
            return false;
        }
        System.arraycopy(array, to, array, from, size - to);
        size -= to - from;
        return true;
    }

    /**
     * @return {@code true} if this set contained the specified element
     */
    public boolean remove(long value) {
        checkWritable();
        int i = indexOf(value);
        if (i >= 0) {
            removeSlice(i, i + 1);
            return true;
        }
        return false;
    }

    /**
     * Removes the value at the given index.
     *
     * @throws IndexOutOfBoundsException if the index is outside {@code [0, size())}
     */
    public void removeAt(int index) {
        checkWritable();
        Objects.checkIndex(index, size);
        removeSlice(index, index + 1);
    }

    /**
     * Removes every value in {@code [from_value, to_value)}.
     * An empty or inverted range removes nothing.
     *
     * @return {@code true} if at least one value was removed
     */
    public boolean removeRange(long from_value, long to_value) {
        checkWritable();
        if (to_value <= from_value) {
            return false;
        }
        return removeSlice(lowerBound(from_value), lowerBound(to_value));
    }

    /**
     * Removes the values at indices in {@code [from_index, to_index)}.
     *
     * @return whether the range was nonempty
     * @throws IndexOutOfBoundsException unless {@code 0 <= from_index <= to_index <= size()}
     */
    public boolean removeAtRange(int from_index, int to_index) {
        checkWritable();
        Objects.checkFromToIndex(from_index, to_index, size);
        return removeSlice(from_index, to_index);
    }

    /**
     * @return {@code true} if this set did not already contain the specified element
     */
    public boolean add(long value) {
        checkWritable();
        int i = indexOf(value);
        if (i >= 0) {
            return false;
        }
        i = ~i;
        array = ArraySupport.insert(array, size, i, value);
        size++;
        return true;
    }

    /**
     * Adds every value in {@code [from_value, to_value)}.
     * An empty or inverted range adds nothing.
     *
     * @return {@code true} if at least one value was inserted
     * @throws OutOfMemoryError if the resulting set cannot fit in an array;
     *                          the set is unchanged in that case
     */
    public boolean addRange(long from_value, long to_value) {
        checkWritable();
        if (to_value <= from_value) {
            return false;
        }
        int from = lowerBound(from_value);
        int to = lowerBound(to_value);
        long missed = to_value - from_value - (to - from);
        if (missed == 0) {
            return false;
        }
        // a negative result means the range spans more than Long.MAX_VALUE,
        // and anything above the array bound cannot be allocated
        if (missed < 0 || missed > Integer.MAX_VALUE - size) {
            throw new OutOfMemoryError();
        }
        int added = (int) missed;
        ensureCapacity(size + added);
        System.arraycopy(array, to, array, to + added, size - to);
        long value = from_value;
        for (int i = from; i < to + added; i++) {
            array[i] = value++;
        }
        size += added;
        return true;
    }

    /**
     * @return {@code true} if at least one value was inserted
     */
    public boolean addAll(LongSet other) {
        return addAll((LongSetView) other);
    }

    /**
     * Adds the current values of the view and returns whether the set changed.
     */
    public boolean addAll(LongSetView other) {
        checkWritable();
        int length = other.size();
        if (length == 0 || other == this) {
            return false;
        }
        if (length == 1) return add(other.first());

        // Count missing values before growing. The two sorted inputs can then
        // be merged from the end without overwriting unread elements.
        int added = length;
        int cursor = lowerBound(other.first());
        for (int i = 0; i < length && cursor < size; i++) {
            var value = other.at(i);
            while (cursor < size && array[cursor] < value) cursor++;
            if (cursor < size && array[cursor] == value) {
                added--;
                cursor++;
            }
        }
        if (added == 0) return false;
        if (added > Integer.MAX_VALUE - size) throw new OutOfMemoryError();
        ensureCapacity(size + added);
        int read = size;
        int write = size + added;
        for (int i = length - 1; i >= 0 && write > read; i--) {
            var value = other.at(i);
            while (read > 0 && array[read - 1] > value) array[--write] = array[--read];
            if (read > 0 && array[read - 1] == value) read--;
            array[--write] = value;
        }
        size += added;
        return true;
    }

    /**
     * @return {@code true} if at least one value was inserted
     */
    public boolean addAll(long[] other) {
        checkWritable();
        Objects.requireNonNull(other);
        int length = other.length;
        if (length == 0) {
            return false;
        }
        ensureCapacity(size + length);
        boolean changed = false;
        for (long v : other) {
            changed |= add(v);
        }
        return changed;
    }

    @Override
    public int size() {
        return size;
    }

    @Override
    public boolean isEmpty() {
        return size == 0;
    }

    private void checkNotEmpty() {
        if (size == 0) {
            throw new NoSuchElementException();
        }
    }

    @Override
    public long at(int index) {
        Objects.checkIndex(index, size);
        return array[index];
    }

    @Override
    public long first() {
        checkNotEmpty();
        return at(0);
    }

    @Override
    public long last() {
        checkNotEmpty();
        return at(size - 1);
    }

    @Override
    public long[] toArray() {
        return Arrays.copyOf(array, size);
    }

    @Override
    public LongStream stream() {
        return Arrays.stream(array, 0, size);
    }

    /**
     * Removes all values.
     */
    public void clear() {
        checkWritable();
        size = 0;
    }

    @Override
    public String toString() {
        return format(this);
    }

    static String format(LongSetView set) {
        int length = set.size();
        if (length <= 0) {
            return "{}";
        }
        StringBuilder buffer = new StringBuilder(length * 12);
        buffer.append('{');
        for (int i = 0; i < length; i++) {
            if (i > 0) {
                buffer.append(", ");
            }
            long key = set.at(i);
            buffer.append(key);
        }
        buffer.append('}');
        return buffer.toString();
    }

    /**
     * Returns whether the other set is non-null and has the same values.
     */
    public boolean contentEquals(LongSet other) {
        if (other == null) {
            return false;
        }
        int length = size;
        if (length != other.size) {
            return false;
        }
        return Arrays.equals(array, 0, size,
                other.array, 0, other.size);
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) return true;
        if (obj instanceof LongSet other) return contentEquals(other);
        return obj instanceof LongSetView other && contentEquals(other);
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

    @Override
    public int computeHashCode() {
        return LongSetView.super.computeHashCode();
    }

    /**
     * Discards spare capacity and returns whether the capacity decreased.
     */
    public boolean trimToSize() {
        checkWritable();
        int length = size;
        if (array.length > length) {
            array = Arrays.copyOf(array, length);
            return true;
        }
        return false;
    }

    @Override
    public Iterator<Long> iterator() {
        return new Iterator<>() {
            int cursor;       // Index of next element to return
            int lastRet = -1; // Index of last element returned; -1 if no such

            public boolean hasNext() {
                return cursor < size;
            }

            public Long next() {
                int i = cursor;
                if (i >= size)
                    throw new NoSuchElementException();
                cursor = i + 1;
                return array[lastRet = i];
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

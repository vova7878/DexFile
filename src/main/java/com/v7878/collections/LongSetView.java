package com.v7878.collections;

import java.util.Iterator;
import java.util.NoSuchElementException;
import java.util.stream.LongStream;

/**
 * Read access to distinct {@code long} values in ascending order. The contents
 * may change through the owner. Two LongSetView instances are equal exactly
 * when they contain the same values.
 */
public sealed interface LongSetView extends Iterable<Long> permits LongSet, LongMap.KeySet {
    /**
     * Returns the number of values.
     */
    int size();

    /**
     * Returns whether the set has no values.
     */
    default boolean isEmpty() {
        return size() == 0;
    }

    /**
     * Returns the index of the value or the bitwise complement of its insertion point.
     */
    int indexOf(long value);

    /**
     * Returns whether the given value is present.
     */
    boolean contains(long value);

    /**
     * Returns the value at the given zero-based index.
     *
     * @throws IndexOutOfBoundsException if the index is outside {@code [0, size())}
     */
    long at(int index);

    /**
     * Returns the smallest value.
     *
     * @throws NoSuchElementException if empty
     */
    long first();

    /**
     * Returns the largest value.
     *
     * @throws NoSuchElementException if empty
     */
    long last();

    /**
     * Returns an independent array in ascending order.
     */
    long[] toArray();

    /**
     * Returns a sequential stream in ascending order. Do not modify the source
     * between creating the stream and completing traversal.
     */
    LongStream stream();

    /**
     * Returns a writable copy, except that a frozen standalone set returns itself.
     */
    LongSet duplicate();

    /**
     * Returns whether the other view is non-null and has the same values.
     */
    default boolean contentEquals(LongSetView other) {
        int length = size();
        if (other == null || length != other.size()) {
            return false;
        }
        for (int i = 0; i < length; i++) {
            if (at(i) != other.at(i)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Starting with one, folds each value in order using
     * {@code h = 31 * h + Long.hashCode(value)}. If the result is zero,
     * {@code hashCode()} returns a fixed nonzero substitute.
     */
    default int computeHashCode() {
        int h = 1;
        for (int i = 0, length = size(); i < length; i++) {
            h = 31 * h + Long.hashCode(at(i));
        }
        return h;
    }

    /**
     * Traverses the current indices in ascending order. Changes before the cursor
     * can skip or repeat values. Only iterators over writable standalone sets
     * support removal, once per successful {@code next()} call.
     */
    @Override
    default Iterator<Long> iterator() {
        return new Iterator<>() {
            private int cursor;

            @Override
            public boolean hasNext() {
                return cursor < size();
            }

            @Override
            public Long next() {
                if (!hasNext()) {
                    throw new NoSuchElementException();
                }
                return at(cursor++);
            }
        };
    }
}

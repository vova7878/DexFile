package com.v7878.collections;

import java.util.Iterator;
import java.util.NoSuchElementException;
import java.util.stream.IntStream;

/**
 * Read access to distinct {@code int} values in ascending order. The contents
 * may change through the owner. Two IntSetView instances are equal exactly
 * when they contain the same values.
 */
public sealed interface IntSetView extends Iterable<Integer> permits IntSet, IntMap.KeySet {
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
    int indexOf(int value);

    /**
     * Returns whether the given value is present.
     */
    boolean contains(int value);

    /**
     * Returns the value at the given zero-based index.
     *
     * @throws IndexOutOfBoundsException if the index is outside {@code [0, size())}
     */
    int at(int index);

    /**
     * Returns the smallest value.
     *
     * @throws NoSuchElementException if empty
     */
    int first();

    /**
     * Returns the largest value.
     *
     * @throws NoSuchElementException if empty
     */
    int last();

    /**
     * Returns an independent array in ascending order.
     */
    int[] toArray();

    /**
     * Returns a sequential stream in ascending order. Do not modify the source
     * between creating the stream and completing traversal.
     */
    IntStream stream();

    /**
     * Returns a writable copy, except that a frozen standalone set returns itself.
     */
    IntSet duplicate();

    /**
     * Returns whether the other view is non-null and has the same values.
     */
    default boolean contentEquals(IntSetView other) {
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
     * {@code h = 31 * h + Integer.hashCode(value)}. If the result is zero,
     * {@code hashCode()} returns a fixed nonzero substitute.
     */
    default int computeHashCode() {
        int h = 1;
        for (int i = 0, length = size(); i < length; i++) {
            h = 31 * h + Integer.hashCode(at(i));
        }
        return h;
    }

    /**
     * Traverses the current indices in ascending order. Changes before the cursor
     * can skip or repeat values. Only iterators over writable standalone sets
     * support removal, once per successful {@code next()} call.
     */
    @Override
    default Iterator<Integer> iterator() {
        return new Iterator<>() {
            private int cursor;

            @Override
            public boolean hasNext() {
                return cursor < size();
            }

            @Override
            public Integer next() {
                if (!hasNext()) {
                    throw new NoSuchElementException();
                }
                return at(cursor++);
            }
        };
    }
}

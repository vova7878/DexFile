package com.v7878.dex.util;

import com.v7878.collections.IndexedMap;
import com.v7878.collections.IndexedSet;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.ToIntBiFunction;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class CollectionUtils {
    public static <T extends Comparable<? super T>> int compareNonNull(T left, T right) {
        return left.compareTo(right);
    }

    public static <T extends Comparable<? super T>> int compareNullable(T left, T right) {
        return left == null ?
                (right == null ? 0 : -1) :
                (right == null ? 1 : left.compareTo(right));
    }

    public static <T extends Comparable<? super T>> int compareLexicographically(
            Iterable<? extends T> left, Iterable<? extends T> right) {
        if (left instanceof List<? extends T> first
                && right instanceof List<? extends T> second) {
            int min = Math.min(first.size(), second.size());
            for (int i = 0; i < min; i++) {
                int out = compareNonNull(first.get(i), second.get(i));
                if (out != 0) return out;
            }
            return Integer.compare(first.size(), second.size());
        }
        var i1 = left.iterator();
        var i2 = right.iterator();
        while (i1.hasNext() && i2.hasNext()) {
            int out = compareNonNull(i1.next(), i2.next());
            if (out != 0) return out;
        }
        return Boolean.compare(i1.hasNext(), i2.hasNext());
    }

    public static <T> int compareLexicographically(
            Comparator<? super T> comparator, Iterable<? extends T> left, Iterable<? extends T> right) {
        if (left instanceof List<? extends T> first
                && right instanceof List<? extends T> second) {
            int min = Math.min(first.size(), second.size());
            for (int i = 0; i < min; i++) {
                int out = comparator.compare(first.get(i), second.get(i));
                if (out != 0) return out;
            }
            return Integer.compare(first.size(), second.size());
        }
        var i1 = left.iterator();
        var i2 = right.iterator();
        while (i1.hasNext() && i2.hasNext()) {
            int out = comparator.compare(i1.next(), i2.next());
            if (out != 0) return out;
        }
        return Boolean.compare(i1.hasNext(), i2.hasNext());
    }

    public static <T> List<T> reverseList(List<T> list) {
        if (list == null) return null;
        return new ImmutableAbstractList<>(list.size()) {
            @Override
            public T get(int index) {
                Objects.checkIndex(index, size());
                return list.get(list.size() - index - 1);
            }
        };
    }

    public static <T> List<T> toUnmodifiableList(Stream<T> stream) {
        //noinspection FuseStreamOperations
        return Collections.unmodifiableList(stream.collect(Collectors.toList()));
    }

    public static <T> void addAll(List<T> list, Iterable<T> iterable) {
        if (iterable == null) return;
        for (T tmp : iterable) {
            list.add(Objects.requireNonNull(tmp));
        }
    }

    public static <T> void removeAll(List<T> list, Iterable<T> iterable) {
        if (iterable == null) return;
        if (iterable instanceof Collection<T> collection) {
            list.removeAll(collection);
        } else for (T tmp : iterable) {
            while (list.remove(tmp)) { /* nop */ }
        }
    }

    /**
     * Whether the two sets hold the same content, compared with the
     * sets' own content equality.
     */
    public static boolean setEquals(IndexedSet<?> left, IndexedSet<?> right) {
        return Objects.equals(left, right);
    }

    /**
     * Whether the two maps hold the same content, compared with the
     * maps' own content equality.
     */
    public static boolean mapEquals(IndexedMap<?, ?> left, IndexedMap<?, ?> right) {
        return Objects.equals(left, right);
    }

    public static <T extends Comparable<? super T>> T[] sortedArray(
            Collection<T> values, T[] empty) {
        T[] out = values.toArray(empty);
        Arrays.sort(out);
        return out;
    }

    /**
     * Copies the values into an array, sorts it with the natural ordering and
     * maps every value to its position. The returned map iterates in that same
     * order, so it is both the pool order and the index lookup.
     */
    public static <T extends Comparable<? super T>> LinkedHashMap<T, Integer> sortedIndexMap(
            Collection<T> values, T[] empty) {
        return sortedIndexMap(values, empty, Function.identity());
    }

    /**
     * Same as the two-argument variant, with the map key taken out of the value.
     */
    public static <T extends Comparable<? super T>, K> LinkedHashMap<K, Integer> sortedIndexMap(
            Collection<T> values, T[] empty, Function<? super T, ? extends K> key) {
        var array = sortedArray(values, empty);
        var out = new LinkedHashMap<K, Integer>(array.length + (array.length >> 1) + 1);
        for (int i = 0; i < array.length; i++) {
            out.put(key.apply(array[i]), IntegerPool.get(i));
        }
        return out;
    }

    public static <A extends Comparable<? super V>, V> int
    binarySearch(A[] a, V key) {
        return binarySearch0(a, 0, a.length, key);
    }

    public static <A extends Comparable<? super V>, V> int
    binarySearch(A[] a, int fromIndex, int toIndex, V key) {
        Objects.checkFromToIndex(fromIndex, toIndex, a.length);
        return binarySearch0(a, fromIndex, toIndex, key);
    }

    private static <A extends Comparable<? super V>, V> int
    binarySearch0(A[] a, int fromIndex, int toIndex, V key) {
        int low = fromIndex;
        int high = toIndex - 1;

        while (low <= high) {
            int mid = (low + high) >>> 1;
            int cmp = a[mid].compareTo(key);

            if (cmp < 0)
                low = mid + 1;
            else if (cmp > 0)
                high = mid - 1;
            else
                return mid; // key found
        }
        return -(low + 1);  // key not found
    }

    public static <A, V> int binarySearch(A[] a, V key, ToIntBiFunction<? super A, ? super V> c) {
        return binarySearch0(a, 0, a.length, key, c);
    }

    public static <A, V> int binarySearch(A[] a, int fromIndex, int toIndex,
                                          V key, ToIntBiFunction<? super A, ? super V> c) {
        Objects.checkFromToIndex(fromIndex, toIndex, a.length);
        return binarySearch0(a, fromIndex, toIndex, key, c);
    }

    private static <A, V> int binarySearch0(A[] a, int fromIndex, int toIndex,
                                            V key, ToIntBiFunction<? super A, ? super V> c) {
        Objects.requireNonNull(c);
        int low = fromIndex;
        int high = toIndex - 1;

        while (low <= high) {
            int mid = (low + high) >>> 1;
            int cmp = c.applyAsInt(a[mid], key);
            if (cmp < 0)
                low = mid + 1;
            else if (cmp > 0)
                high = mid - 1;
            else
                return mid; // key found
        }
        return -(low + 1);  // key not found
    }
}

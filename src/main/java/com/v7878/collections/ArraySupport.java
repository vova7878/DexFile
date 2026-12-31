package com.v7878.collections;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Iterator;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import java.util.function.IntSupplier;
import java.util.function.ToIntFunction;

final class ArraySupport {
    private ArraySupport() {
    }

    static <T> Iterator<T> iterator(IntSupplier size, IntFunction<T> get, boolean descending,
                                    Runnable checkWritable, IntConsumer removeAt) {
        return new Iterator<>() {
            private int cursor = descending ? size.getAsInt() : 0;
            private int last = -1;

            @Override
            public boolean hasNext() {
                int length = size.getAsInt();
                return descending ? cursor > 0 && cursor <= length : cursor < length;
            }

            @Override
            public T next() {
                if (!hasNext()) {
                    throw new NoSuchElementException();
                }
                last = descending ? --cursor : cursor++;
                return get.apply(last);
            }

            @Override
            public void remove() {
                if (removeAt == null) {
                    throw new UnsupportedOperationException();
                }
                checkWritable.run();
                if (last < 0) {
                    throw new IllegalStateException();
                }
                removeAt.accept(last);
                cursor = last;
                last = -1;
            }
        };
    }

    static void removeRange(Object[] array, int size, int from, int to) {
        System.arraycopy(array, to, array, from, size - to);
        Arrays.fill(array, size - (to - from), size, null);
    }

    // Finish all caller comparisons before overwriting any slots.
    @SuppressWarnings("unchecked")
    static BitSet removals(Object[] keys, int size, Iterable<?> elements, boolean retain) {
        Object[] sorted;
        if (elements instanceof ArrayIndexedSet<?> set) {
            sorted = set.toArray();
        } else {
            var buffer = new ArrayList<>();
            for (var element : elements) {
                buffer.add(Objects.requireNonNull(element));
            }
            sorted = buffer.toArray();
            Arrays.sort(sorted);
        }
        var removed = new BitSet();
        int probe = 0;
        for (int index = 0; index < size; index++) {
            int order = 1;
            while (probe < sorted.length) {
                order = ((Comparable<Object>) sorted[probe]).compareTo(keys[index]);
                if (order >= 0) {
                    break;
                }
                probe++;
            }
            if ((order == 0) != retain) {
                removed.set(index);
            }
        }
        return removed;
    }

    static int compact(Object[] array, int size, BitSet removed) {
        int write = removed.nextSetBit(0);
        if (write < 0) {
            return size;
        }
        for (int read = write + 1; read < size; read++) {
            if (!removed.get(read)) {
                array[write++] = array[read];
            }
        }
        Arrays.fill(array, write, size, null);
        return write;
    }

    private static int growSize(int size) {
        if (size == Integer.MAX_VALUE) {
            throw new OutOfMemoryError("Array size exceeds the integer range");
        }
        return Math.max(size + 1, size * 2);
    }

    public static int[] insert(int[] array, int size, int index, int value) {
        assert size <= array.length;
        assert index <= size;
        if (size < array.length) {
            if (index < size) {
                System.arraycopy(array, index, array, index + 1, size - index);
            }
            array[index] = value;
            return array;
        }
        var new_array = new int[growSize(size)];
        System.arraycopy(array, 0, new_array, 0, index);
        if (index < size) {
            System.arraycopy(array, index, new_array, index + 1, size - index);
        }
        new_array[index] = value;
        return new_array;
    }

    public static Object[] insert(Object[] array, int size, int index, Object value) {
        assert size <= array.length;
        assert index <= size;
        if (size < array.length) {
            if (index < size) {
                System.arraycopy(array, index, array, index + 1, size - index);
            }
            array[index] = value;
            return array;
        }
        var new_array = new Object[growSize(size)];
        System.arraycopy(array, 0, new_array, 0, index);
        if (index < size) {
            System.arraycopy(array, index, new_array, index + 1, size - index);
        }
        new_array[index] = value;
        return new_array;
    }

    public static long[] insert(long[] array, int size, int index, long value) {
        assert size <= array.length;
        assert index <= size;
        if (size < array.length) {
            if (index < size) {
                System.arraycopy(array, index, array, index + 1, size - index);
            }
            array[index] = value;
            return array;
        }
        var new_array = new long[growSize(size)];
        System.arraycopy(array, 0, new_array, 0, index);
        if (index < size) {
            System.arraycopy(array, index, new_array, index + 1, size - index);
        }
        new_array[index] = value;
        return new_array;
    }

    // Version without range checks
    public static int binarySearch(int[] a, int from, int to, int key) {
        int low = from;
        int high = to - 1;

        while (low <= high) {
            int mid = (low + high) >>> 1;
            int midVal = a[mid];

            if (midVal < key)
                low = mid + 1;
            else if (midVal > key)
                high = mid - 1;
            else
                return mid; // key found
        }
        return -(low + 1);  // key not found
    }

    // Version without range checks
    public static int binarySearch(long[] a, int from, int to, long key) {
        int low = from;
        int high = to - 1;

        while (low <= high) {
            int mid = (low + high) >>> 1;
            long midVal = a[mid];

            if (midVal < key)
                low = mid + 1;
            else if (midVal > key)
                high = mid - 1;
            else
                return mid; // key found
        }
        return -(low + 1);  // key not found
    }

    // Version without range checks
    @SuppressWarnings("unchecked")
    public static int binarySearch(Object[] a, int from, int to, Object key) {
        int low = from;
        int high = to - 1;

        while (low <= high) {
            int mid = (low + high) >>> 1;
            int cmp = ((Comparable<Object>) a[mid]).compareTo(key);

            if (cmp < 0)
                low = mid + 1;
            else if (cmp > 0)
                high = mid - 1;
            else
                return mid; // key found
        }
        return -(low + 1);  // key not found
    }

    // Version without range checks
    @SuppressWarnings("unchecked")
    public static int binarySearch(Object[] a, int from, int to, ToIntFunction<?> c) {
        int low = from;
        int high = to - 1;

        while (low <= high) {
            int mid = (low + high) >>> 1;
            int cmp = ((ToIntFunction<Object>) c).applyAsInt(a[mid]);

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

package com.v7878.collections;

import com.v7878.dex.util.EmptyArrays;
import com.v7878.dex.util.HashUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Spliterator;
import java.util.Spliterators;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import java.util.function.ToIntFunction;

/**
 * The {@link IndexedSet} implementation.
 * <p>
 * A mutation invalidates every index: the surviving elements shift.
 * A frozen set never mutates again, and the windows of
 * {@link #subSet(int, int)} share its content with no copying.
 */
public final class ArrayIndexedSet<E extends Comparable<? super E>>
        implements IndexedSet<E> {
    private Object[] array;
    private int offset;
    private int size;
    private boolean ro;
    private transient int hash = HashUtils.NO_HASH;

    public ArrayIndexedSet() {
        this(0);
    }

    public ArrayIndexedSet(int initialCapacity) {
        this.array = initialCapacity <= 0 ? EmptyArrays.OBJECT
                : new Object[initialCapacity];
        this.offset = 0;
        this.size = 0;
        this.ro = false;
    }

    /**
     * Always a writable copy of {@code other}'s window.
     */
    public ArrayIndexedSet(ArrayIndexedSet<E> other) {
        var length = other.size;
        this.size = length;
        if (length == 0) {
            this.array = EmptyArrays.OBJECT;
        } else {
            this.array = Arrays.copyOfRange(other.array,
                    other.offset, other.offset + length);
        }
        this.offset = 0;
        this.ro = false;
    }

    // Every window shares a frozen parent's array, so a non-zero
    // offset always implies ro
    ArrayIndexedSet(Object[] array, int offset, int size, boolean ro) {
        this.array = array;
        this.offset = offset;
        this.size = size;
        this.ro = ro;
    }

    private static final ArrayIndexedSet<?> EMPTY = new ArrayIndexedSet<>(
            EmptyArrays.OBJECT, 0, 0, true);

    @SuppressWarnings("unchecked")
    static <E extends Comparable<? super E>> ArrayIndexedSet<E> empty() {
        return (ArrayIndexedSet<E>) EMPTY;
    }

    /**
     * Adopts {@code sorted} as the backing array without copying, sorting
     * or validation and returns a frozen set: the array must hold only
     * {@code E} instances in ascending order with no {@code compareTo}
     * duplicates and must never be modified afterwards.
     */
    public static <E extends Comparable<? super E>> ArrayIndexedSet<E> ofSorted(
            Object[] sorted) {
        Objects.requireNonNull(sorted);
        return new ArrayIndexedSet<>(sorted, 0, sorted.length, true);
    }

    @Override
    public ArrayIndexedSet<E> duplicate() {
        return ro ? this : new ArrayIndexedSet<>(this);
    }

    @Override
    public ArrayIndexedSet<E> freeze() {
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
        if (array.length - offset < minCapacity) {
            array = Arrays.copyOf(array, offset + minCapacity);
        }
    }

    public boolean trimToSize() {
        checkWritable();
        int length = offset + size;
        if (array.length > length) {
            array = Arrays.copyOf(array, length);
            return true;
        }
        return false;
    }

    @SuppressWarnings("unchecked")
    private E elementAt(int index) {
        return (E) array[offset + index];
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
    public E get(int index) {
        Objects.checkIndex(index, size);
        return elementAt(index);
    }

    @Override
    public int indexOf(E element) {
        Objects.requireNonNull(element);
        return search(element);
    }

    // ArraySupport returns absolute indices; the container's indices are
    // relative to the window offset
    private int search(Object key) {
        int i = ArraySupport.binarySearch(array, offset, offset + size, key);
        return i >= 0 ? i - offset : i + offset;
    }

    @Override
    public boolean contains(E element) {
        Objects.requireNonNull(element);
        return indexOf(element) >= 0;
    }

    @Override
    public boolean containsAll(Iterable<?> elements) {
        Objects.requireNonNull(elements);
        for (var element : elements) {
            if (search(element) < 0) {
                return false;
            }
        }
        return true;
    }

    @Override
    public boolean containsExactly(E element) {
        Objects.requireNonNull(element);
        int i = indexOf(element);
        return i >= 0 && Objects.equals(elementAt(i), element);
    }

    private int lowerBoundOf(E element) {
        int i = indexOf(element);
        return i >= 0 ? i : ~i;
    }

    private int upperBoundOf(E element) {
        int i = indexOf(element);
        return i >= 0 ? i + 1 : ~i;
    }

    private void insertAt(int index, E element) {
        array = ArraySupport.insert(array, offset + size,
                offset + index, element);
        size++;
    }

    private void removeAtRaw(int index) {
        int from = offset + index + 1;
        int end = offset + size;
        if (from < end) {
            System.arraycopy(array, from, array, offset + index, end - from);
        }
        size--;
    }

    @Override
    public boolean add(E element) {
        checkWritable();
        Objects.requireNonNull(element);
        int i = indexOf(element);
        if (i >= 0) {
            return false;
        }
        insertAt(~i, element);
        return true;
    }

    @Override
    public boolean append(E element) {
        checkWritable();
        Objects.requireNonNull(element);
        if (size == 0) {
            insertAt(0, element);
            return true;
        }
        int out = elementAt(size - 1).compareTo(element);
        if (out < 0) {
            insertAt(size, element);
            return true;
        }
        if (out == 0) {
            return false;
        }
        return add(element);
    }

    @Override
    public E remove(E element) {
        checkWritable();
        Objects.requireNonNull(element);
        int i = indexOf(element);
        if (i >= 0) {
            return removeAt(i);
        }
        return null;
    }

    @Override
    public boolean removeExactly(E element) {
        checkWritable();
        Objects.requireNonNull(element);
        int i = indexOf(element);
        if (i >= 0 && Objects.equals(elementAt(i), element)) {
            removeAtRaw(i);
            return true;
        }
        return false;
    }

    @Override
    public E removeAt(int index) {
        checkWritable();
        Objects.checkIndex(index, size);
        var out = elementAt(index);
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
            System.arraycopy(array, offset + toIndex, array, offset + fromIndex,
                    size - toIndex);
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
    public boolean addAll(Iterable<? extends E> elements) {
        if (elements == null) {
            return false;
        }
        checkWritable();
        if (size == 0 && elements instanceof ArrayIndexedSet<?> set) {
            if (set.size > 0) {
                array = Arrays.copyOfRange(set.array,
                        set.offset, set.offset + set.size);
                offset = 0;
                size = set.size;
                return true;
            }
            return false;
        }
        boolean changed = false;
        for (E element : elements) {
            changed |= add(element);
        }
        return changed;
    }

    @Override
    public void replaceAll(Iterable<? extends E> elements) {
        if (elements == null) {
            return;
        }
        checkWritable();
        for (E element : elements) {
            Objects.requireNonNull(element);
            int i = indexOf(element);
            if (i >= 0) {
                array[offset + i] = element;
            } else {
                insertAt(~i, element);
            }
        }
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
    public boolean removeRange(E fromElement, E toElement) {
        return removeRange(fromElement, true, toElement, false);
    }

    @Override
    public boolean removeRange(E fromElement, boolean fromInclusive,
                               E toElement, boolean toInclusive) {
        checkWritable();
        Objects.requireNonNull(fromElement);
        Objects.requireNonNull(toElement);
        int lo = fromInclusive ? lowerBoundOf(fromElement) : upperBoundOf(fromElement);
        int hi = toInclusive ? upperBoundOf(toElement) : lowerBoundOf(toElement);
        return lo < hi && removeAtRange(lo, hi);
    }

    @Override
    public boolean removeRange(ToIntFunction<? super E> fromComparison,
                               ToIntFunction<? super E> toComparison) {
        return removeRange(fromComparison, true, toComparison, false);
    }

    @Override
    public boolean removeRange(ToIntFunction<? super E> fromComparison,
                               boolean fromInclusive,
                               ToIntFunction<? super E> toComparison,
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
     * this set's window are walked in lockstep and the window compacted
     * in place, keeping the elements whose order occurs in the argument
     * exactly when {@code keep} is set.
     */
    private boolean bulkFilter(Iterable<?> elements, boolean keep) {
        checkWritable();
        Object[] orders = sortedOrdersOf(elements);
        int w = 0, j = 0;
        boolean modified = false;
        for (int i = 0; i < size; i++) {
            E element = elementAt(i);
            while (j < orders.length && compareKeys(orders[j], element) < 0) {
                j++;
            }
            boolean match = j < orders.length
                    && compareKeys(orders[j], element) == 0;
            if (match == keep) {
                array[offset + w++] = element;
            } else {
                modified = true;
            }
        }
        size = w;
        return modified;
    }

    /**
     * The argument's elements as a naturally sorted array: the sorted
     * window of an {@link ArrayIndexedSet} argument, a sorted copy of
     * any other iterable.
     */
    static Object[] sortedOrdersOf(Iterable<?> elements) {
        if (elements instanceof ArrayIndexedSet<?> set) {
            return Arrays.copyOfRange(set.array,
                    set.offset, set.offset + set.size);
        }
        var buffer = new ArrayList<>();
        for (var element : elements) {
            buffer.add(element);
        }
        Object[] orders = buffer.toArray();
        Arrays.sort(orders);
        return orders;
    }

    @SuppressWarnings("unchecked")
    static int compareKeys(Object key, Object element) {
        return ((Comparable<Object>) key).compareTo(element);
    }

    @Override
    public E first() {
        checkNotEmpty();
        return elementAt(0);
    }

    @Override
    public E last() {
        checkNotEmpty();
        return elementAt(size - 1);
    }

    @Override
    public E lower(E e) {
        Objects.requireNonNull(e);
        int i = indexOf(e);
        i = i >= 0 ? i - 1 : ~i - 1;
        return i >= 0 ? elementAt(i) : null;
    }

    @Override
    public E floor(E e) {
        Objects.requireNonNull(e);
        int i = indexOf(e);
        i = i >= 0 ? i : ~i - 1;
        return i >= 0 ? elementAt(i) : null;
    }

    @Override
    public E ceiling(E e) {
        Objects.requireNonNull(e);
        int i = indexOf(e);
        i = i >= 0 ? i : ~i;
        return i < size ? elementAt(i) : null;
    }

    @Override
    public E higher(E e) {
        Objects.requireNonNull(e);
        int i = indexOf(e);
        i = i >= 0 ? i + 1 : ~i;
        return i < size ? elementAt(i) : null;
    }

    @Override
    public E pollFirst() {
        checkWritable();
        if (size == 0) {
            return null;
        }
        var out = elementAt(0);
        removeAtRaw(0);
        return out;
    }

    @Override
    public E pollLast() {
        checkWritable();
        if (size == 0) {
            return null;
        }
        var out = elementAt(size - 1);
        removeAtRaw(size - 1);
        return out;
    }

    @Override
    public E find(ToIntFunction<? super E> comparison) {
        int i = findIndex(comparison);
        return i >= 0 ? elementAt(i) : null;
    }

    @Override
    public int findIndex(ToIntFunction<? super E> comparison) {
        Objects.requireNonNull(comparison);
        return search(comparison);
    }

    private int search(ToIntFunction<?> comparison) {
        int i = ArraySupport.binarySearch(array, offset, offset + size,
                comparison);
        return i >= 0 ? i - offset : i + offset;
    }

    @Override
    public int lowerBound(ToIntFunction<? super E> comparison) {
        int i = findIndex(comparison);
        return i >= 0 ? i : ~i;
    }

    @Override
    public int upperBound(ToIntFunction<? super E> comparison) {
        int i = findIndex(comparison);
        return i >= 0 ? i + 1 : ~i;
    }

    @Override
    public E lower(ToIntFunction<? super E> comparison) {
        int i = lowerBound(comparison) - 1;
        return i >= 0 ? elementAt(i) : null;
    }

    @Override
    public E floor(ToIntFunction<? super E> comparison) {
        int i = upperBound(comparison) - 1;
        return i >= 0 ? elementAt(i) : null;
    }

    @Override
    public E ceiling(ToIntFunction<? super E> comparison) {
        int i = lowerBound(comparison);
        return i < size ? elementAt(i) : null;
    }

    @Override
    public E higher(ToIntFunction<? super E> comparison) {
        int i = upperBound(comparison);
        return i < size ? elementAt(i) : null;
    }

    private ArrayIndexedSet<E> window(int fromIndex, int toIndex) {
        Objects.checkFromToIndex(fromIndex, toIndex, size);
        if (ro) {
            return new ArrayIndexedSet<>(array, offset + fromIndex,
                    toIndex - fromIndex, true);
        }
        int length = toIndex - fromIndex;
        if (length == 0) {
            return empty();
        }
        var a = new Object[length];
        System.arraycopy(array, offset + fromIndex, a, 0, length);
        return new ArrayIndexedSet<>(a, 0, length, true);
    }

    @Override
    public IndexedSet<E> subSet(int fromIndex, int toIndex) {
        return window(fromIndex, toIndex);
    }

    @Override
    public IndexedSet<E> subSet(E fromElement, boolean fromInclusive,
                                E toElement, boolean toInclusive) {
        Objects.requireNonNull(fromElement);
        Objects.requireNonNull(toElement);
        if (fromElement.compareTo(toElement) > 0) {
            throw new IllegalArgumentException("fromElement > toElement");
        }
        int lo = fromInclusive ? lowerBoundOf(fromElement)
                : upperBoundOf(fromElement);
        int hi = toInclusive ? upperBoundOf(toElement)
                : lowerBoundOf(toElement);
        return lo > hi ? empty() : window(lo, hi);
    }

    @Override
    public IndexedSet<E> headSet(E toElement, boolean inclusive) {
        Objects.requireNonNull(toElement);
        int hi = inclusive ? upperBoundOf(toElement)
                : lowerBoundOf(toElement);
        return window(0, hi);
    }

    @Override
    public IndexedSet<E> tailSet(E fromElement, boolean inclusive) {
        Objects.requireNonNull(fromElement);
        int lo = inclusive ? lowerBoundOf(fromElement)
                : upperBoundOf(fromElement);
        return window(lo, size);
    }

    @Override
    public IndexedSet<E> subSet(E fromElement, E toElement) {
        return subSet(fromElement, true, toElement, false);
    }

    @Override
    public IndexedSet<E> headSet(E toElement) {
        return headSet(toElement, false);
    }

    @Override
    public IndexedSet<E> tailSet(E fromElement) {
        return tailSet(fromElement, true);
    }

    @Override
    public IndexedSet<E> subSet(ToIntFunction<? super E> fromComparison,
                                ToIntFunction<? super E> toComparison) {
        Objects.requireNonNull(fromComparison);
        Objects.requireNonNull(toComparison);
        int lo = lowerBound(fromComparison);
        int hi = lowerBound(toComparison);
        return lo > hi ? empty() : window(lo, hi);
    }

    @Override
    public IndexedSet<E> headSet(ToIntFunction<? super E> toComparison) {
        Objects.requireNonNull(toComparison);
        return window(0, lowerBound(toComparison));
    }

    @Override
    public IndexedSet<E> tailSet(ToIntFunction<? super E> fromComparison) {
        Objects.requireNonNull(fromComparison);
        return window(lowerBound(fromComparison), size);
    }

    @Override
    public Iterator<E> iterator() {
        return new Iterator<>() {
            int cursor;       // Index of next element to return
            int lastRet = -1; // Index of last element returned; -1 if no such

            @Override
            public boolean hasNext() {
                return cursor < size;
            }

            @Override
            public E next() {
                int i = cursor;
                if (i >= size) {
                    throw new NoSuchElementException();
                }
                cursor = i + 1;
                return elementAt(lastRet = i);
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
    public Iterator<E> descendingIterator() {
        return new Iterator<>() {
            int cursor = size; // Index of the next element, going down
            int lastRet = -1;

            @Override
            public boolean hasNext() {
                return cursor > 0;
            }

            @Override
            public E next() {
                int i = cursor - 1;
                if (i < 0) {
                    throw new NoSuchElementException();
                }
                cursor = i;
                return elementAt(lastRet = i);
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
    public IndexedSet<E> descendingSet() {
        return new ReversedSetView<>(this);
    }

    @Override
    public void forEach(Consumer<? super E> action) {
        Objects.requireNonNull(action);
        for (int i = 0; i < size; i++) {
            action.accept(elementAt(i));
        }
    }

    @Override
    public Spliterator<E> spliterator() {
        int flags = Spliterator.ORDERED | Spliterator.SORTED
                | Spliterator.DISTINCT | Spliterator.NONNULL;
        if (ro) {
            flags |= Spliterator.IMMUTABLE;
        }
        return Spliterators.spliterator(iterator(), size(), flags);
    }

    @Override
    public Object[] toArray() {
        return Arrays.copyOfRange(array, offset, offset + size);
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> T[] toArray(T[] a) {
        Objects.requireNonNull(a);
        if (a.length < size) {
            T[] out = Arrays.copyOf(a, size);
            for (int i = 0; i < size; i++) {
                out[i] = (T) array[offset + i];
            }
            return out;
        }
        for (int i = 0; i < size; i++) {
            a[i] = (T) array[offset + i];
        }
        if (a.length > size) {
            a[size] = null;
        }
        return a;
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> T[] toArray(IntFunction<T[]> generator) {
        Objects.requireNonNull(generator);
        T[] out = generator.apply(size);
        for (int i = 0; i < size; i++) {
            out[i] = (T) array[offset + i];
        }
        return out;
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
            h = 31 * h + Objects.hashCode(elementAt(i));
        }
        return h;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof ArrayIndexedSet<?> other)) {
            return false;
        }
        if (size != other.size) {
            return false;
        }
        for (int i = 0; i < size; i++) {
            if (!Objects.equals(elementAt(i), other.elementAt(i))) {
                return false;
            }
        }
        return true;
    }

    @Override
    public String toString() {
        if (size == 0) {
            return "[]";
        }
        var buffer = new StringBuilder(size * 8);
        buffer.append('[');
        for (int i = 0; i < size; i++) {
            if (i > 0) {
                buffer.append(", ");
            }
            buffer.append(elementAt(i));
        }
        return buffer.append(']').toString();
    }

    /**
     * The backing set presented in reverse: every operation delegates
     * with the bounds, the indices and the navigation directions
     * swapped.
     */
    static final class ReversedSetView<E extends Comparable<? super E>>
            implements IndexedSet<E> {
        private final ArrayIndexedSet<E> set;

        ReversedSetView(ArrayIndexedSet<E> set) {
            this.set = set;
        }

        // a view index maps to the mirrored backing index
        private int rev(int index) {
            return set.size() - 1 - index;
        }

        private int revMiss(int i) {
            return i >= 0 ? rev(i) : ~(set.size() - ~i);
        }

        @Override
        public int size() {
            return set.size();
        }

        @Override
        public boolean isEmpty() {
            return set.isEmpty();
        }

        @Override
        public IndexedSet<E> freeze() {
            set.freeze();
            return this;
        }

        @Override
        public IndexedSet<E> duplicate() {
            return set.duplicate().descendingSet();
        }

        @Override
        public E get(int index) {
            return set.get(rev(index));
        }

        @Override
        public int indexOf(E element) {
            return revMiss(set.indexOf(element));
        }

        @Override
        public boolean contains(E element) {
            return set.contains(element);
        }

        @Override
        public boolean containsAll(Iterable<?> elements) {
            return set.containsAll(elements);
        }

        @Override
        public boolean containsExactly(E element) {
            return set.containsExactly(element);
        }

        @Override
        public boolean add(E element) {
            return set.add(element);
        }

        @Override
        public boolean append(E element) {
            return set.add(element);
        }

        @Override
        public boolean addAll(Iterable<? extends E> elements) {
            return set.addAll(elements);
        }

        @Override
        public void replaceAll(Iterable<? extends E> elements) {
            set.replaceAll(elements);
        }

        @Override
        public E remove(E element) {
            return set.remove(element);
        }

        @Override
        public boolean removeExactly(E element) {
            return set.removeExactly(element);
        }

        @Override
        public boolean removeAll(Iterable<?> elements) {
            return set.removeAll(elements);
        }

        @Override
        public boolean retainAll(Iterable<?> elements) {
            return set.retainAll(elements);
        }

        @Override
        public boolean removeRange(E fromElement, E toElement) {
            return set.removeRange(fromElement, toElement);
        }

        @Override
        public boolean removeRange(E fromElement, boolean fromInclusive,
                                   E toElement, boolean toInclusive) {
            return set.removeRange(fromElement, fromInclusive, toElement, toInclusive);
        }

        @Override
        public boolean removeRange(ToIntFunction<? super E> fromComparison,
                                   ToIntFunction<? super E> toComparison) {
            return set.removeRange(fromComparison, toComparison);
        }

        @Override
        public boolean removeRange(ToIntFunction<? super E> fromComparison,
                                   boolean fromInclusive,
                                   ToIntFunction<? super E> toComparison,
                                   boolean toInclusive) {
            return set.removeRange(fromComparison, fromInclusive,
                    toComparison, toInclusive);
        }

        @Override
        public E removeAt(int index) {
            return set.removeAt(rev(index));
        }

        @Override
        public boolean removeAtRange(int fromIndex, int toIndex) {
            return set.removeAtRange(set.size() - toIndex, set.size() - fromIndex);
        }

        @Override
        public void clear() {
            set.clear();
        }

        @Override
        public E first() {
            return set.last();
        }

        @Override
        public E last() {
            return set.first();
        }

        @Override
        public E pollFirst() {
            return set.pollLast();
        }

        @Override
        public E pollLast() {
            return set.pollFirst();
        }

        @Override
        public E lower(E element) {
            return set.higher(element);
        }

        @Override
        public E floor(E element) {
            return set.ceiling(element);
        }

        @Override
        public E ceiling(E element) {
            return set.floor(element);
        }

        @Override
        public E higher(E element) {
            return set.lower(element);
        }

        @Override
        public E find(ToIntFunction<? super E> comparison) {
            return set.find(comparison);
        }

        @Override
        public int findIndex(ToIntFunction<? super E> comparison) {
            return revMiss(set.findIndex(comparison));
        }

        @Override
        public int lowerBound(ToIntFunction<? super E> comparison) {
            return set.size() - set.upperBound(comparison);
        }

        @Override
        public int upperBound(ToIntFunction<? super E> comparison) {
            return set.size() - set.lowerBound(comparison);
        }

        @Override
        public E lower(ToIntFunction<? super E> comparison) {
            return set.higher(comparison);
        }

        @Override
        public E floor(ToIntFunction<? super E> comparison) {
            return set.ceiling(comparison);
        }

        @Override
        public E ceiling(ToIntFunction<? super E> comparison) {
            return set.floor(comparison);
        }

        @Override
        public E higher(ToIntFunction<? super E> comparison) {
            return set.lower(comparison);
        }

        @Override
        public IndexedSet<E> subSet(int fromIndex, int toIndex) {
            return set.subSet(set.size() - toIndex, set.size() - fromIndex)
                    .descendingSet();
        }

        @Override
        public IndexedSet<E> subSet(E fromElement, boolean fromInclusive,
                                    E toElement, boolean toInclusive) {
            return set.subSet(toElement, toInclusive,
                    fromElement, fromInclusive).descendingSet();
        }

        @Override
        public IndexedSet<E> headSet(E toElement, boolean inclusive) {
            return set.tailSet(toElement, inclusive).descendingSet();
        }

        @Override
        public IndexedSet<E> tailSet(E fromElement, boolean inclusive) {
            return set.headSet(fromElement, inclusive).descendingSet();
        }

        @Override
        public IndexedSet<E> subSet(E fromElement, E toElement) {
            return subSet(fromElement, true, toElement, false);
        }

        @Override
        public IndexedSet<E> headSet(E toElement) {
            return headSet(toElement, false);
        }

        @Override
        public IndexedSet<E> tailSet(E fromElement) {
            return tailSet(fromElement, true);
        }

        @Override
        public IndexedSet<E> subSet(ToIntFunction<? super E> fromComparison,
                                    ToIntFunction<? super E> toComparison) {
            return set.subSet(fromComparison, toComparison).descendingSet();
        }

        @Override
        public IndexedSet<E> headSet(ToIntFunction<? super E> toComparison) {
            return set.subSet(set.upperBound(toComparison), set.size())
                    .descendingSet();
        }

        @Override
        public IndexedSet<E> tailSet(ToIntFunction<? super E> fromComparison) {
            return set.subSet(0, set.upperBound(fromComparison))
                    .descendingSet();
        }

        @Override
        public Spliterator<E> spliterator() {
            int flags = Spliterator.ORDERED | Spliterator.DISTINCT
                    | Spliterator.NONNULL;
            if (set.ro) {
                flags |= Spliterator.IMMUTABLE;
            }
            return Spliterators.spliterator(iterator(), size(), flags);
        }

        @Override
        public Iterator<E> iterator() {
            return set.descendingIterator();
        }

        @Override
        public Iterator<E> descendingIterator() {
            return set.iterator();
        }

        @Override
        public IndexedSet<E> descendingSet() {
            return set;
        }
    }
}
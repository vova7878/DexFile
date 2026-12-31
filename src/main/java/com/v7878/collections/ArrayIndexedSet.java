package com.v7878.collections;

import com.v7878.dex.util.EmptyArrays;

import java.util.Arrays;
import java.util.BitSet;
import java.util.ConcurrentModificationException;
import java.util.Iterator;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Spliterator;
import java.util.Spliterators;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

/**
 * An indexed set with constant-time positional access and logarithmic lookup.
 * Insertion and removal can shift subsequent indices.
 */
public final class ArrayIndexedSet<E extends Comparable<? super E>>
        extends AbstractIndexedSet<E> {
    private Object[] array;
    private final int offset;
    private int size;
    private boolean frozen;
    private int revision;

    /**
     * Creates an empty writable set.
     */
    public ArrayIndexedSet() {
        this(0);
    }

    /**
     * Creates an empty writable set with the requested capacity.
     * Nonpositive capacities reserve no space.
     */
    public ArrayIndexedSet(int initialCapacity) {
        this.array = initialCapacity <= 0 ? EmptyArrays.OBJECT
                : new Object[initialCapacity];
        this.offset = 0;
        this.size = 0;
        this.frozen = false;
    }

    /**
     * Creates a writable shallow copy, even if {@code other} is frozen.
     */
    public ArrayIndexedSet(ArrayIndexedSet<E> other) {
        var length = other.size;
        this.size = length;
        if (length == 0) {
            this.array = EmptyArrays.OBJECT;
        } else {
            this.array = other.toArray();
        }
        this.offset = 0;
        this.frozen = false;
        this.revision = 0;
    }

    // Only frozen windows may have a nonzero offset.
    ArrayIndexedSet(Object[] array, int offset, int size, boolean frozen) {
        this.array = array;
        this.offset = offset;
        this.size = size;
        this.frozen = frozen;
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
        return frozen ? this : new ArrayIndexedSet<>(this);
    }

    @Override
    public ArrayIndexedSet<E> freeze() {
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
     * Reserves space for at least {@code minCapacity} elements.
     *
     * @throws UnsupportedOperationException if frozen
     */
    public void ensureCapacity(int minCapacity) {
        checkWritable();
        if (array.length - offset < minCapacity) {
            array = Arrays.copyOf(array, offset + minCapacity);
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
        if (array.length > length) {
            array = Arrays.copyOf(array, length);
            return true;
        }
        return false;
    }

    @SuppressWarnings("unchecked")
    @Override
    E elementAt(int index) {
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
        checkWritable();
        array = ArraySupport.insert(array, offset + size,
                offset + index, element);
        size++;
        revision++;
    }

    @Override
    public boolean add(E element) {
        checkWritable();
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
        int i = indexOf(element);
        if (i >= 0) {
            return removeAt(i);
        }
        return null;
    }

    @Override
    public boolean removeExactly(E element) {
        checkWritable();
        int i = indexOf(element);
        if (i >= 0 && Objects.equals(elementAt(i), element)) {
            removeAtRange(i, i + 1);
            return true;
        }
        return false;
    }

    @Override
    public E removeAt(int index) {
        checkWritable();
        Objects.checkIndex(index, size);
        var out = elementAt(index);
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
        ArraySupport.removeRange(array, size, fromIndex, toIndex);
        size -= toIndex - fromIndex;
        revision++;
        return true;
    }

    @Override
    public void clear() {
        removeAtRange(0, size);
    }

    @Override
    public boolean addAll(Iterable<? extends E> elements) {
        if (elements == null) {
            return false;
        }
        checkWritable();
        if (size == 0 && elements instanceof ArrayIndexedSet<?> set) {
            if (set.size > 0) {
                array = set.toArray();
                size = set.size;
                revision++;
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
                checkWritable();
                array[offset + i] = element;
                revision++;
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
        int expected = revision;
        int lo = fromInclusive ? lowerBound(fromComparison)
                : upperBound(fromComparison);
        int hi = toInclusive ? upperBound(toComparison)
                : lowerBound(toComparison);
        checkUnmodified(expected);
        return lo < hi && removeAtRange(lo, hi);
    }

    @Override
    public boolean removeIf(Predicate<? super E> filter) {
        return removeIf(filter, false);
    }

    private boolean removeIf(Predicate<? super E> filter, boolean descending) {
        checkWritable();
        Objects.requireNonNull(filter);
        int expected = revision;
        var removed = new BitSet();
        for (int i = 0; i < size; i++) {
            int index = descending ? size - 1 - i : i;
            if (filter.test(elementAt(index))) {
                removed.set(index);
            }
            checkUnmodified(expected);
        }
        return removeMarked(removed);
    }

    private boolean bulkFilter(Iterable<?> elements, boolean retain) {
        checkWritable();
        int expected = revision;
        var removed = ArraySupport.removals(array, size, elements, retain);
        checkUnmodified(expected);
        return removeMarked(removed);
    }

    private boolean removeMarked(BitSet removed) {
        if (removed.isEmpty()) {
            return false;
        }
        size = ArraySupport.compact(array, size, removed);
        revision++;
        return true;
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
        int i = lowerBoundOf(e) - 1;
        return i >= 0 ? elementAt(i) : null;
    }

    @Override
    public E floor(E e) {
        int i = upperBoundOf(e) - 1;
        return i >= 0 ? elementAt(i) : null;
    }

    @Override
    public E ceiling(E e) {
        int i = lowerBoundOf(e);
        return i < size ? elementAt(i) : null;
    }

    @Override
    public E higher(E e) {
        int i = upperBoundOf(e);
        return i < size ? elementAt(i) : null;
    }

    @Override
    public E pollFirst() {
        checkWritable();
        if (size == 0) {
            return null;
        }
        var out = elementAt(0);
        removeAtRange(0, 1);
        return out;
    }

    @Override
    public E pollLast() {
        checkWritable();
        if (size == 0) {
            return null;
        }
        var out = elementAt(size - 1);
        removeAtRange(size - 1, size);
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
        if (frozen) {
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
            throw new IllegalArgumentException("Start element follows end element");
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
        return ArraySupport.iterator(this::size, this::elementAt, false,
                this::checkWritable, this::removeAt);
    }

    @Override
    public Iterator<E> descendingIterator() {
        return ArraySupport.iterator(this::size, this::elementAt, true,
                this::checkWritable, this::removeAt);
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
        if (frozen) {
            flags |= Spliterator.IMMUTABLE;
        }
        return Spliterators.spliterator(iterator(), size(), flags);
    }

    @Override
    public Object[] toArray() {
        return Arrays.copyOfRange(array, offset, offset + size, Object[].class);
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> T[] toArray(T[] array) {
        T[] out = array.length < size ? Arrays.copyOf(array, size) : array;
        for (int i = 0; i < size; i++) {
            out[i] = (T) this.array[offset + i];
        }
        if (out.length > size) {
            out[size] = null;
        }
        return out;
    }

    /**
     * The backing set presented in reverse: every operation delegates
     * with the bounds, the indices and the navigation directions
     * swapped.
     */
    static final class ReversedSetView<E extends Comparable<? super E>>
            extends AbstractIndexedSet<E> {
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
        boolean isFrozen() {
            return set.isFrozen();
        }

        @Override
        public IndexedSet<E> duplicate() {
            return isFrozen() ? this : set.duplicate().descendingSet();
        }

        @Override
        E elementAt(int index) {
            return set.elementAt(rev(index));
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
        public boolean removeIf(Predicate<? super E> filter) {
            return set.removeIf(filter, true);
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
            return removeRange(fromElement, true, toElement, false);
        }

        @Override
        public boolean removeRange(E fromElement, boolean fromInclusive,
                                   E toElement, boolean toInclusive) {
            return set.removeRange(toElement, toInclusive, fromElement, fromInclusive);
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
            return set.removeRange(toComparison, toInclusive,
                    fromComparison, fromInclusive);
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
            int from = lowerBound(fromComparison);
            int to = lowerBound(toComparison);
            return subSet(from, Math.max(from, to));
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
            if (set.frozen) {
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

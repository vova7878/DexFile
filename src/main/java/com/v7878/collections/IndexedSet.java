package com.v7878.collections;

import java.util.Arrays;
import java.util.Iterator;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Spliterator;
import java.util.function.IntFunction;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

/**
 * A set indexed in natural element order, or in reverse order for a descending view.
 * Elements are non-null.
 * A comparison result of zero identifies a single element; operations ending in
 * {@code Exactly} additionally require equality. Two indexed sets are equal when
 * their elements are equal at each index and their sizes match.
 * <p>
 * Indices start at zero. Invalid indices and invalid half-open index ranges throw
 * {@link IndexOutOfBoundsException}. Iterators read by index and are not fail-fast;
 * changes before the cursor can skip or repeat elements.
 * <p>
 * Ranges follow this set's iteration order. Inverted element bounds throw
 * {@link IllegalArgumentException} for {@code subSet}; inverted comparison bounds
 * yield an empty range. {@code removeRange} removes nothing for inverted bounds.
 * All subSet, headSet and tailSet results are frozen snapshots. They may share
 * storage with a frozen source.
 * <p>
 * A unary comparison compares a stored element to a target in natural order, even
 * in descending views. Return a negative number before the target, zero at the
 * target and a positive number after it. Results are undefined if the signs do
 * not follow natural order or more than one element matches.
 * <p>
 * A set obtained from a map is a live read-only view. Its mutators always throw
 * {@link UnsupportedOperationException}.
 * Bulk mutators on other sets ignore a null iterable, including {@code retainAll}.
 * Callbacks must not modify or freeze this set.
 */
public sealed interface IndexedSet<E extends Comparable<? super E>>
        extends Iterable<E> permits AbstractIndexedSet {

    /**
     * The shared frozen empty set.
     */
    static <E extends Comparable<? super E>> IndexedSet<E> empty() {
        return ArrayIndexedSet.empty();
    }

    /**
     * Permanently prevents mutation and returns this set. Repeated calls are harmless.
     * Mutators throw {@link UnsupportedOperationException} when frozen.
     * Freezing a key or entry view also freezes its map.
     * Elements must retain stable equality and hash codes once frozen.
     */
    IndexedSet<E> freeze();

    /**
     * Returns this set if frozen, otherwise an independent writable shallow copy
     * in the same iteration order.
     */
    IndexedSet<E> duplicate();

    /**
     * The element count.
     */
    int size();

    /**
     * Whether this set is empty.
     */
    boolean isEmpty();

    /**
     * The element at {@code index}.
     */
    E get(int index);

    /**
     * The index of the element comparing equal to {@code element}, or
     * {@code ~(insertion point)} when absent.
     */
    int indexOf(E element);

    /**
     * Whether an element comparing equal to {@code element} is kept.
     */
    boolean contains(E element);

    /**
     * Whether an element comparing equal to {@code element} is kept
     * and also {@code equals} it.
     */
    boolean containsExactly(E element);

    /**
     * Whether every element of {@code elements} has an element of its
     * order kept here; an empty argument is contained.
     *
     * @throws NullPointerException if the iterable is null
     */
    boolean containsAll(Iterable<?> elements);

    /**
     * Adds {@code element} unless an element comparing equal to it is
     * already kept; that element stays unchanged.
     *
     * @return {@code true} when no element of this order was kept
     */
    boolean add(E element);

    /**
     * Adds {@code element} as {@link #add} does; tailored for input
     * that arrives in ascending order.
     *
     * @return {@code true} when no element of this order was kept
     */
    boolean append(E element);

    /**
     * Adds each element as element-wise {@link #add} does, so of the
     * elements sharing one order the first is kept.
     *
     * @return {@code true} when this set changed
     */
    boolean addAll(Iterable<? extends E> elements);

    /**
     * Inserts each element, replacing any element that compares equal.
     * The last element of each comparison group wins.
     */
    void replaceAll(Iterable<? extends E> elements);

    /**
     * Removes the element comparing equal to {@code element}.
     *
     * @return the removed element, or {@code null} when the order was
     * absent
     */
    E remove(E element);

    /**
     * Removes the element comparing equal to {@code element} only
     * when it also {@code equals} it.
     *
     * @return {@code true} when an element was removed
     */
    boolean removeExactly(E element);

    /**
     * Removes every element whose order occurs in {@code elements},
     * consulting the argument by order only and never through
     * {@code equals}.
     *
     * @return {@code true} when this set changed
     */
    boolean removeAll(Iterable<?> elements);

    /**
     * Keeps only the elements whose order occurs in {@code elements},
     * consulting the argument by order only and never through
     * {@code equals}.
     *
     * @return {@code true} when this set changed
     */
    boolean retainAll(Iterable<?> elements);

    /**
     * Removes the elements at and above {@code fromElement} and below
     * {@code toElement}: the {@code subSet(fromElement, toElement)}
     * range.
     *
     * @return {@code true} when an element was removed
     */
    boolean removeRange(E fromElement, E toElement);

    /**
     * Removes the elements between {@code fromElement} and
     * {@code toElement}, each bound included exactly when its flag is
     * set: the {@code subSet(fromElement, fromInclusive, toElement,
     * toInclusive)} range.
     *
     * @return {@code true} when an element was removed
     */
    boolean removeRange(E fromElement, boolean fromInclusive,
                        E toElement, boolean toInclusive);

    /**
     * Removes the elements between the from-target and the to-target
     * in this set's order: the {@code subSet(fromComparison,
     * toComparison)} range.
     *
     * @return {@code true} when an element was removed
     */
    boolean removeRange(ToIntFunction<? super E> fromComparison,
                        ToIntFunction<? super E> toComparison);

    /**
     * Removes the elements between the from-target and the to-target
     * in this set's order, each target included exactly when its flag
     * is set.
     *
     * @return {@code true} when an element was removed
     */
    boolean removeRange(ToIntFunction<? super E> fromComparison,
                        boolean fromInclusive,
                        ToIntFunction<? super E> toComparison,
                        boolean toInclusive);

    /**
     * Removes every element matching {@code filter}.
     *
     * @return {@code true} when this set changed
     */
    default boolean removeIf(Predicate<? super E> filter) {
        Objects.requireNonNull(filter);
        boolean removed = false;
        var it = iterator();
        while (it.hasNext()) {
            if (filter.test(it.next())) {
                it.remove();
                removed = true;
            }
        }
        return removed;
    }

    /**
     * Removes the element at {@code index}.
     *
     * @return the removed element
     */
    E removeAt(int index);

    /**
     * Removes the elements at {@code [fromIndex, toIndex)}.
     *
     * @return {@code true} when a non-empty range was removed
     */
    boolean removeAtRange(int fromIndex, int toIndex);

    /**
     * Removes every element.
     */
    void clear();

    /**
     * Removes and returns the smallest element, or {@code null} when
     * empty.
     */
    E pollFirst();

    /**
     * Removes and returns the largest element, or {@code null} when
     * empty.
     */
    E pollLast();

    /**
     * The smallest element.
     *
     * @throws NoSuchElementException if empty
     */
    E first();

    /**
     * The largest element.
     *
     * @throws NoSuchElementException if empty
     */
    E last();

    /**
     * The greatest element sorting strictly before {@code element}, or
     * {@code null}.
     */
    E lower(E element);

    /**
     * The greatest element not sorting after {@code element}, or
     * {@code null}.
     */
    E floor(E element);

    /**
     * The least element not sorting before {@code element}, or
     * {@code null}.
     */
    E ceiling(E element);

    /**
     * The least element sorting strictly after {@code element}, or
     * {@code null}.
     */
    E higher(E element);

    /**
     * The element matching the comparison, or {@code null}.
     */
    E find(ToIntFunction<? super E> comparison);

    /**
     * The index of the element the comparison targets, or
     * {@code ~(insertion point)} when absent.
     */
    int findIndex(ToIntFunction<? super E> comparison);

    /**
     * First index whose element does not sort before the target;
     * {@code size()} past the end.
     */
    int lowerBound(ToIntFunction<? super E> comparison);

    /**
     * First index whose element sorts after the target; {@code size()}
     * past the end.
     */
    int upperBound(ToIntFunction<? super E> comparison);

    /**
     * The greatest element sorting strictly before the comparison
     * target, or {@code null}.
     */
    E lower(ToIntFunction<? super E> comparison);

    /**
     * The greatest element not sorting after the comparison target,
     * or {@code null}.
     */
    E floor(ToIntFunction<? super E> comparison);

    /**
     * The least element not sorting before the comparison target, or
     * {@code null}.
     */
    E ceiling(ToIntFunction<? super E> comparison);

    /**
     * The least element sorting strictly after the comparison target,
     * or {@code null}.
     */
    E higher(ToIntFunction<? super E> comparison);

    /**
     * The {@code [fromIndex, toIndex)} window.
     * <p>
     * With {@code E == Integer} the int literals resolve to this index
     * form and not to the element form; box the arguments to pick the
     * element form.
     */
    IndexedSet<E> subSet(int fromIndex, int toIndex);

    /**
     * The elements between {@code fromElement} and {@code toElement}, including each
     * bound only when its flag is set.
     */
    IndexedSet<E> subSet(E fromElement, boolean fromInclusive,
                         E toElement, boolean toInclusive);

    /**
     * The elements below {@code toElement}, the bound included when
     * {@code inclusive}.
     */
    IndexedSet<E> headSet(E toElement, boolean inclusive);

    /**
     * The elements following {@code fromElement}, including the bound if requested.
     */
    IndexedSet<E> tailSet(E fromElement, boolean inclusive);

    /**
     * The elements at and above {@code fromElement} and below
     * {@code toElement}.
     */
    IndexedSet<E> subSet(E fromElement, E toElement);

    /**
     * The elements below {@code toElement}.
     */
    IndexedSet<E> headSet(E toElement);

    /**
     * The elements at and above {@code fromElement}.
     */
    IndexedSet<E> tailSet(E fromElement);

    /**
     * The elements between the from-target and the to-target in this
     * set's order: the from-target included when present, the
     * to-target excluded, and an empty set when the from-target sorts
     * after the to-target.
     */
    IndexedSet<E> subSet(ToIntFunction<? super E> fromComparison,
                         ToIntFunction<? super E> toComparison);

    /**
     * The elements before the comparison target in this set's order,
     * the target itself excluded.
     */
    IndexedSet<E> headSet(ToIntFunction<? super E> toComparison);

    /**
     * The elements from the comparison target to the end of this set's
     * order, the target included when present.
     */
    IndexedSet<E> tailSet(ToIntFunction<? super E> fromComparison);

    /**
     * This set's elements in iteration order.
     */
    default Object[] toArray() {
        return toArray(Object[]::new);
    }

    /**
     * This set's elements in iteration order, stored into
     * {@code array} when it fits: a longer array gets {@code null}
     * right after the content, a shorter one is replaced by a
     * same-runtime-type array of this size.
     */
    @SuppressWarnings("unchecked")
    default <T> T[] toArray(T[] array) {
        Objects.requireNonNull(array);
        int size = size();
        T[] out = array.length < size ? Arrays.copyOf(array, size) : array;
        int i = 0;
        for (var element : this) {
            out[i++] = (T) element;
        }
        if (out.length > size) {
            out[size] = null;
        }
        return out;
    }

    /**
     * Passes this set's size to {@code generator}, then fills the result as for
     * {@link #toArray(Object[])}.
     */
    default <T> T[] toArray(IntFunction<T[]> generator) {
        return toArray(generator.apply(size()));
    }

    /**
     * A sequential stream over the elements in iteration order.
     */
    default Stream<E> stream() {
        return StreamSupport.stream(spliterator(), false);
    }

    /**
     * A parallel stream over the elements.
     */
    default Stream<E> parallelStream() {
        return StreamSupport.stream(spliterator(), true);
    }

    /**
     * The spliterator over the elements in iteration order: ordered,
     * distinct and non-null, sorted for an ascending presentation,
     * and reporting immutable while this set is frozen.
     */
    @Override
    Spliterator<E> spliterator();

    /**
     * The iterator walking this set from the largest element down.
     */
    Iterator<E> descendingIterator();

    /**
     * A live view in reverse order. Mutations and freezing affect both presentations.
     */
    IndexedSet<E> descendingSet();
}

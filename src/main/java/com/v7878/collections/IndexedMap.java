package com.v7878.collections;

import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.ToIntFunction;

/**
 * A sorted map of partially ordered keys with index access and a
 * freeze/duplicate lifecycle.
 * <p>
 * Iteration and the indices follow the key order, and one pair is
 * kept per key order: two keys that compare equal never coexist, even
 * when they are not {@code equals}. Index {@code 0} holds the pair
 * with the smallest key; every index accessor checks
 * {@code 0 <= index < size()}. Values may be {@code null}, keys may
 * not, and a mapping to {@code null} counts as kept: the key
 * exists.
 * <p>
 * The key queries come in two modes: by order, working with the pair
 * whose key compares equal to the argument, and exactly, additionally
 * requiring {@code equals} on that key. Every mutation works by
 * order and throws {@link UnsupportedOperationException} after
 * {@link #freeze()}; the bulk operations treat a {@code null}
 * argument as empty.
 * <p>
 * Every subMap/headMap/tailMap range is an unmodifiable view sharing
 * this map's content when it is frozen, and a detached frozen copy
 * when it is mutable. The keySet, entrySet and values views are
 * different: live and read-only, every read follows this map's
 * current state, so a change to a mutable map appears in them at
 * once, and every view mutator throws
 * {@link UnsupportedOperationException}.
 * <p>
 * The view iterators read by index from the current state: growth
 * beyond the cursor extends the walk and shrinkage ends it early,
 * while a change below the cursor shifts the upcoming elements; the
 * descending iterator starts at the element that was largest at its
 * creation.
 * <p>
 * Searches take an external unary comparator over the keys: it
 * receives a container key and returns the sign of that key compared
 * to the sought target the closure captures. Negative means the key
 * sorts before the target, {@code 0} a match, positive after it. The
 * comparator must agree with the keys' natural order: when it orders
 * them differently, or its order is coarser - it returns {@code 0}
 * for keys that {@code compareTo} distinguishes - the result is
 * undefined.
 */
public sealed interface IndexedMap<K extends Comparable<? super K>, V>
        extends Iterable<IndexedMap.Entry<K, V>>
        permits AbstractIndexedMap {

    /**
     * An immutable key-value pair ordered by key: {@code compareTo}
     * compares the keys and ignores the values.
     */
    record Entry<K extends Comparable<? super K>, V>(K key, V value)
            implements Comparable<Entry<K, V>> {
        @Override
        public int compareTo(Entry<K, V> other) {
            return key.compareTo(other.key);
        }
    }

    /**
     * The shared frozen empty map.
     */
    static <K extends Comparable<? super K>, V> IndexedMap<K, V> empty() {
        return ArrayIndexedMap.empty();
    }

    /**
     * Seals and returns {@code this}; idempotent.
     */
    IndexedMap<K, V> freeze();

    /**
     * {@code this} when frozen; a writable copy when mutable.
     */
    IndexedMap<K, V> duplicate();

    /**
     * The pair count.
     */
    int size();

    /**
     * Whether no pair is kept.
     */
    default boolean isEmpty() {
        return size() == 0;
    }

    /**
     * The index of the pair whose key compares equal to {@code key},
     * or {@code ~(insertion point)} when the order is absent.
     */
    int indexOfKey(K key);

    /**
     * Whether a pair whose key compares equal to {@code key} is kept.
     */
    boolean containsKey(K key);

    /**
     * Whether a pair whose key compares equal to {@code key} is kept
     * and that key also {@code equals} it.
     */
    boolean containsKeyExactly(K key);

    /**
     * The value under the key comparing equal to {@code key}, or
     * {@code null} when the order is absent.
     */
    V get(K key);

    /**
     * The value under the key comparing equal to {@code key}, or
     * {@code defaultValue} when the order is absent.
     */
    V getOrDefault(K key, V defaultValue);

    /**
     * The key at {@code index}.
     */
    K keyAt(int index);

    /**
     * The value at {@code index}.
     */
    V valueAt(int index);

    /**
     * The pair at {@code index}.
     */
    Entry<K, V> entryAt(int index);

    /**
     * Whether a pair with an {@code equals}-equal {@code value} is
     * kept.
     */
    boolean containsValue(Object value);

    /**
     * Puts the pair, and the value under a key comparing equal to
     * {@code key} is replaced.
     *
     * @return the previous value, or {@code null} when absent
     */
    V put(K key, V value);

    /**
     * Puts the pair as {@link #put} does, skipping the search when
     * {@code key} sorts above the current last key.
     *
     * @return the previous value, or {@code null} when absent
     */
    V append(K key, V value);

    /**
     * Puts the pair when the order of {@code key} is absent.
     *
     * @return the previous value, or {@code null} when absent
     */
    V putIfAbsent(K key, V value);

    /**
     * Replaces the value under the key comparing equal to
     * {@code key} when one is kept.
     *
     * @return {@code true} when a value was replaced
     */
    boolean replace(K key, V value);

    /**
     * Replaces the value under the key comparing equal to
     * {@code key} only when that value equals {@code oldValue}.
     *
     * @return {@code true} when a value was replaced
     */
    boolean replace(K key, V oldValue, V newValue);

    /**
     * Puts the value of {@code mappingFunction} under the key
     * comparing equal to {@code key} when the order is absent; a
     * {@code null} result leaves the order absent.
     *
     * @return the current value under the key
     */
    V computeIfAbsent(K key,
                      Function<? super K, ? extends V> mappingFunction);

    /**
     * Replaces the value under the key comparing equal to
     * {@code key} with the value of {@code remappingFunction} while a
     * pair is kept; a {@code null} result removes the pair.
     *
     * @return the new value, or {@code null} when no pair is kept
     */
    V computeIfPresent(K key,
                       BiFunction<? super K, ? super V, ? extends V> remappingFunction);

    /**
     * Replaces the value under the key comparing equal to
     * {@code key} with the value of {@code remappingFunction}; a
     * {@code null} result removes the pair or leaves the order
     * absent.
     *
     * @return the new value, or {@code null} when no pair is kept
     */
    V compute(K key,
              BiFunction<? super K, ? super V, ? extends V> remappingFunction);

    /**
     * Puts {@code value} under the key comparing equal to
     * {@code key} when the order is absent, and otherwise replaces
     * the value with {@code remappingFunction} applied to the kept
     * value and {@code value}; a {@code null} result removes the
     * pair.
     *
     * @return the new value, or {@code null} when no pair is kept
     */
    V merge(K key, V value,
            BiFunction<? super V, ? super V, ? extends V> remappingFunction);

    /**
     * Puts each pair of {@code entries} as {@link #put} does.
     */
    void putAll(Iterable<? extends Entry<K, V>> entries);

    /**
     * Removes the pair whose key compares equal to {@code key}, when
     * one is kept.
     *
     * @return the removed value, or {@code null} when no pair was
     * removed or the value was {@code null}
     */
    V remove(K key);

    /**
     * Removes the pair only when its key compares equal to
     * {@code key} and its value equals {@code value}.
     *
     * @return {@code true} when a pair was removed
     */
    boolean remove(K key, V value);

    /**
     * Removes the pair whose key compares equal to {@code key} only
     * when that key also {@code equals} it.
     *
     * @return the removed value, or {@code null} when no pair was
     * removed or the value was {@code null}
     */
    V removeExactly(K key);

    /**
     * Removes every pair whose key order occurs in {@code keys},
     * consulting the argument by order only and never through
     * {@code equals}.
     *
     * @return {@code true} when this map changed
     */
    boolean removeAll(Iterable<?> keys);

    /**
     * Keeps only the pairs whose key order occurs in {@code keys},
     * consulting the argument by order only and never through
     * {@code equals}.
     *
     * @return {@code true} when this map changed
     */
    boolean retainAll(Iterable<?> keys);

    /**
     * Removes the pairs at and above {@code fromKey} and below
     * {@code toKey}: the {@code subMap(fromKey, toKey)} range.
     *
     * @return {@code true} when a pair was removed
     */
    boolean removeRange(K fromKey, K toKey);

    /**
     * Removes the pairs between {@code fromKey} and {@code toKey},
     * each bound included exactly when its flag is set: the
     * {@code subMap(fromKey, fromInclusive, toKey, toInclusive)}
     * range.
     *
     * @return {@code true} when a pair was removed
     */
    boolean removeRange(K fromKey, boolean fromInclusive,
                        K toKey, boolean toInclusive);

    /**
     * Removes the pairs between the from-target and the to-target in
     * this map's order: the {@code subMap(fromComparison,
     * toComparison)} range.
     *
     * @return {@code true} when a pair was removed
     */
    boolean removeRange(ToIntFunction<? super K> fromComparison,
                        ToIntFunction<? super K> toComparison);

    /**
     * Removes the pairs between the from-target and the to-target in
     * this map's order, each target included exactly when its flag is
     * set.
     *
     * @return {@code true} when a pair was removed
     */
    boolean removeRange(ToIntFunction<? super K> fromComparison,
                        boolean fromInclusive,
                        ToIntFunction<? super K> toComparison,
                        boolean toInclusive);

    /**
     * Removes the pair at {@code index}.
     *
     * @return the removed value; {@code null} when it was
     * {@code null}
     */
    V removeAt(int index);

    /**
     * Removes the pairs at {@code [fromIndex, toIndex)}.
     *
     * @return {@code true} when a non-empty range was removed
     */
    boolean removeAtRange(int fromIndex, int toIndex);

    /**
     * Removes every pair.
     */
    void clear();

    /**
     * Removes and returns the pair with the smallest key, or
     * {@code null} when empty.
     */
    Entry<K, V> pollFirstEntry();

    /**
     * Removes and returns the pair with the largest key, or
     * {@code null} when empty.
     */
    Entry<K, V> pollLastEntry();

    /**
     * The smallest key.
     */
    K firstKey();

    /**
     * The largest key.
     */
    K lastKey();

    /**
     * The pair with the smallest key, or {@code null} when empty.
     */
    Entry<K, V> firstEntry();

    /**
     * The pair with the largest key, or {@code null} when empty.
     */
    Entry<K, V> lastEntry();

    /**
     * The greatest key sorting strictly before {@code key}, or
     * {@code null}.
     */
    K lowerKey(K key);

    /**
     * The greatest key not sorting after {@code key}, or
     * {@code null}.
     */
    K floorKey(K key);

    /**
     * The least key not sorting before {@code key}, or {@code null}.
     */
    K ceilingKey(K key);

    /**
     * The least key sorting strictly after {@code key}, or
     * {@code null}.
     */
    K higherKey(K key);

    /**
     * The pair under the greatest key sorting strictly before
     * {@code key}, or {@code null}.
     */
    Entry<K, V> lowerEntry(K key);

    /**
     * The pair under the greatest key not sorting after {@code key},
     * or {@code null}.
     */
    Entry<K, V> floorEntry(K key);

    /**
     * The pair under the least key not sorting before {@code key}, or
     * {@code null}.
     */
    Entry<K, V> ceilingEntry(K key);

    /**
     * The pair under the least key sorting strictly after
     * {@code key}, or {@code null}.
     */
    Entry<K, V> higherEntry(K key);

    /**
     * The exact key the comparison targets, or {@code null}.
     */
    K findKey(ToIntFunction<? super K> comparison);

    /**
     * The index of the key the comparison targets, or
     * {@code ~(insertion point)} when the order is absent.
     */
    int findKeyIndex(ToIntFunction<? super K> comparison);

    /**
     * First index whose key does not sort before the target;
     * {@code size()} past the end.
     */
    int lowerBound(ToIntFunction<? super K> comparison);

    /**
     * First index whose key sorts after the target; {@code size()}
     * past the end.
     */
    int upperBound(ToIntFunction<? super K> comparison);

    /**
     * The greatest key sorting strictly before the comparison target,
     * or {@code null}.
     */
    K lowerKey(ToIntFunction<? super K> comparison);

    /**
     * The greatest key not sorting after the comparison target, or
     * {@code null}.
     */
    K floorKey(ToIntFunction<? super K> comparison);

    /**
     * The least key not sorting before the comparison target, or
     * {@code null}.
     */
    K ceilingKey(ToIntFunction<? super K> comparison);

    /**
     * The least key sorting strictly after the comparison target, or
     * {@code null}.
     */
    K higherKey(ToIntFunction<? super K> comparison);

    /**
     * The {@code [fromIndex, toIndex)} window.
     * <p>
     * With {@code K == Integer} the int literals resolve to this index
     * form and not to the key form; box the arguments to pick the key
     * form.
     */
    IndexedMap<K, V> subMap(int fromIndex, int toIndex);

    /**
     * The pairs at and above {@code fromKey} and below {@code toKey},
     * each bound included exactly when its flag is set.
     */
    IndexedMap<K, V> subMap(K fromKey, boolean fromInclusive,
                            K toKey, boolean toInclusive);

    /**
     * The pairs below {@code toKey}, the bound included when
     * {@code inclusive}.
     */
    IndexedMap<K, V> headMap(K toKey, boolean inclusive);

    /**
     * The pairs at and above {@code fromKey}, the bound included when
     * {@code inclusive}.
     */
    IndexedMap<K, V> tailMap(K fromKey, boolean inclusive);

    /**
     * The pairs at and above {@code fromKey} and below {@code toKey}.
     */
    IndexedMap<K, V> subMap(K fromKey, K toKey);

    /**
     * The pairs below {@code toKey}.
     */
    IndexedMap<K, V> headMap(K toKey);

    /**
     * The pairs at and above {@code fromKey}.
     */
    IndexedMap<K, V> tailMap(K fromKey);

    /**
     * The pairs between the from-target and the to-target in this
     * map's order: the from-target included when present, the
     * to-target excluded, and an empty map when the from-target sorts
     * after the to-target.
     */
    IndexedMap<K, V> subMap(ToIntFunction<? super K> fromComparison,
                            ToIntFunction<? super K> toComparison);

    /**
     * The pairs before the comparison target in this map's order, the
     * target itself excluded.
     */
    IndexedMap<K, V> headMap(ToIntFunction<? super K> toComparison);

    /**
     * The pairs from the comparison target to the end of this map's
     * order, the target included when present.
     */
    IndexedMap<K, V> tailMap(ToIntFunction<? super K> fromComparison);

    /**
     * The iterator walking the keys from the smallest up.
     */
    Iterator<K> keyIterator();

    /**
     * The iterator walking the keys from the largest down.
     */
    Iterator<K> descendingKeyIterator();

    /**
     * The iterator walking the values in key order.
     */
    Iterator<V> valueIterator();

    /**
     * The iterator walking the pairs from the largest key down.
     */
    Iterator<Entry<K, V>> descendingEntryIterator();

    /**
     * Runs {@code action} for every pair in key order.
     */
    default void forEach(BiConsumer<? super K, ? super V> action) {
        Objects.requireNonNull(action);
        for (var entry : this) {
            action.accept(entry.key(), entry.value());
        }
    }

    /**
     * This map's content presented in reverse: iteration, indices and
     * the navigation bounds run from the largest key down.
     */
    IndexedMap<K, V> descendingMap();

    /**
     * The keys in key order.
     */
    IndexedSet<K> keySet();

    /**
     * The pairs in key order.
     */
    IndexedSet<Entry<K, V>> entrySet();

    /**
     * The values in key order.
     */
    List<V> values();
}

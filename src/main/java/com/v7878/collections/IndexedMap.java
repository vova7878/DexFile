package com.v7878.collections;

import java.util.Iterator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.ToIntFunction;

/**
 * A map indexed in natural key order, or in reverse order for a descending view.
 * Keys are non-null. A mapping to a null value counts as present.
 * A comparison result of zero identifies a single key; operations ending in
 * {@code Exactly} additionally require equality. Two indexed maps are equal when
 * their keys and values are equal at each index and their sizes match.
 * <p>
 * Indices start at zero. Invalid indices and invalid half-open index ranges throw
 * {@link IndexOutOfBoundsException}. Iterators read by index and are not fail-fast;
 * changes before the cursor can skip or repeat entries.
 * <p>
 * Ranges follow this map's iteration order. Inverted key bounds throw
 * {@link IllegalArgumentException} for {@code subMap}; inverted comparison bounds
 * yield an empty range. {@code removeRange} removes nothing for inverted bounds.
 * All subMap, headMap and tailMap results are frozen snapshots. They may share
 * storage with a frozen source.
 * <p>
 * A unary comparison compares a stored key to a target in natural order, even
 * in descending views. Return a negative number before the target, zero at the
 * target and a positive number after it. Results are undefined if the signs do
 * not follow natural order or more than one key matches.
 * <p>
 * Entries are immutable snapshots. The key, entry and value views are live and
 * read-only. Changes to the map appear in them immediately.
 * Bulk mutators ignore a null iterable, including {@code retainAll}.
 * Callbacks must not modify or freeze this map.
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
     * Permanently prevents mutation and returns this map. Repeated calls are harmless.
     * Mutators throw {@link UnsupportedOperationException} when frozen, except for
     * {@code putIfAbsent}, {@code replace}, conditional {@code remove},
     * {@code computeIfAbsent} and {@code computeIfPresent} when their condition
     * is false. A frozen map never invokes a mapping or remapping function.
     * Keys and values must retain stable equality and hash codes once frozen.
     */
    IndexedMap<K, V> freeze();

    /**
     * Returns this map if frozen, otherwise an independent writable shallow copy
     * in the same iteration order.
     */
    IndexedMap<K, V> duplicate();

    /**
     * The pair count.
     */
    int size();

    /**
     * Whether this map is empty.
     */
    default boolean isEmpty() {
        return size() == 0;
    }

    /**
     * The index of the pair whose key compares equal to {@code key},
     * or {@code ~(insertion point)} when absent.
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
     * {@code null} when absent.
     */
    V get(K key);

    /**
     * The value under the key comparing equal to {@code key}, or
     * {@code defaultValue} when absent.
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
     * A snapshot of the pair at {@code index}.
     */
    Entry<K, V> entryAt(int index);

    /**
     * Whether any stored value equals {@code value}, including null.
     */
    boolean containsValue(Object value);

    /**
     * Associates {@code key} with {@code value}. If a key compares equal,
     * retains the original key and replaces only its value.
     *
     * @return the previous value, or {@code null} when absent
     */
    V put(K key, V value);

    /**
     * Equivalent to {@link #put}, optimized for ascending input.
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
     * comparing equal to {@code key} when absent; a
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
     * Puts the non-null {@code value} under the key comparing equal to
     * {@code key} when absent, and otherwise replaces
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
     *
     * @throws NoSuchElementException if empty
     */
    K firstKey();

    /**
     * The largest key.
     *
     * @throws NoSuchElementException if empty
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
     * The key matching the comparison, or {@code null}.
     */
    K findKey(ToIntFunction<? super K> comparison);

    /**
     * The index of the key the comparison targets, or
     * {@code ~(insertion point)} when absent.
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
     * The pairs between {@code fromKey} and {@code toKey}, including
     * each bound only when its flag is set.
     */
    IndexedMap<K, V> subMap(K fromKey, boolean fromInclusive,
                            K toKey, boolean toInclusive);

    /**
     * The pairs below {@code toKey}, the bound included when
     * {@code inclusive}.
     */
    IndexedMap<K, V> headMap(K toKey, boolean inclusive);

    /**
     * The pairs following {@code fromKey}, including the bound if requested.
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
     * A live view in reverse order. Mutations and freezing affect both presentations.
     */
    IndexedMap<K, V> descendingMap();

    /**
     * The keys in key order. Freezing this view freezes the map.
     */
    IndexedSet<K> keySet();

    /**
     * The pairs in key order. Freezing this view freezes the map.
     */
    IndexedSet<Entry<K, V>> entrySet();

    /**
     * The values in key order.
     */
    List<V> values();
}

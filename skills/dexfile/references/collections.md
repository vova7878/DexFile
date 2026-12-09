# Sorted collections

`com.v7878.collections` holds two container families over sorted arrays. The indexed family -
`IndexedSet` and `IndexedMap`, implemented by `ArrayIndexedSet` and `ArrayIndexedMap` - carries
`Comparable` reference elements and keys, the way the model's member, annotation, try-block and
switch-element sets do. The primitive family - `IntMap<E>`, `IntSet`, `LongMap<E>`, `LongSet` -
keys addresses, registers and pool indexes without boxing. The indexed family is an own API
rooted at `Iterable` - it implements no `java.util` collection interface, so export content
through `toArray` or `stream`, never `new ArrayList<>(set)`.

## Indexed family contract

| Aspect | Contract |
|---|---|
| Order | natural only - the element and key types are bounded by `Comparable`; elements or keys ascend by `compareTo`, index `0` is the smallest; iteration, `toArray()` and `toString()` follow |
| Keying | one element per comparison order: two elements that compare equal never coexist, even when they are not `equals` |
| Queries | by order (the plain names) work with the element whose order equals the argument's; `containsExactly`/`containsKeyExactly`/`removeExactly` additionally require `equals` on the found element or key; every mutation works by order |
| Bounds | index accessors check `0 <= index < size()` (`IndexOutOfBoundsException`); index ranges are half-open, an inverted one throws `IndexOutOfBoundsException`; the element forms of `subSet`/`subMap` with `from > to` throw `IllegalArgumentException`, while the unary window forms return an empty container and `removeRange` returns `false` |
| Freeze | `freeze()` trims, seals and returns `this`; mutators then throw `UnsupportedOperationException`; idempotent |
| Lazy RO | on a frozen map a conditional mutator with a kept or mismatched key reads quietly, and every write path checks writability before any caller-supplied function runs; `compute`/`merge` check first because their functions run on every path |
| Copy | `duplicate()` returns `this` when frozen and a writable copy when mutable; the copy constructor always yields a writable copy of the argument's window |
| Windows | the `subSet`/`subMap` forms return a zero-copy unmodifiable view over a frozen parent and a detached frozen copy from a mutable one |
| Live views | the map's `keySet`, `entrySet` and `values` are read-only views over the parent itself: zero-copy, never a snapshot, so `size()` and content are always the parent's current ones and a parent mutation shows up in them at once; every mutator throws `UnsupportedOperationException`, the iterators read by index and are not fail-fast (a change below the cursor shifts the upcoming elements), and a descending map presents them in key-descending order; `values` follows the `java.util.List` equality and hash contract, while the set views use the family's content equality |
| Search | the unary forms take a `ToIntFunction` that receives a container element (key) and returns its sign against the sought target: negative sorts before it, `0` matches, positive after it; a comparator that disagrees with the natural order, or is coarser - it returns `0` for elements `compareTo` distinguishes - makes the result undefined |
| Bulk | the `Iterable` forms treat a `null` argument as empty, checked before the writability test; `add`/`addAll` keep the first of one order, `replaceAll` the last; `containsAll`/`removeAll`/`retainAll` consult the argument by order only, never through `equals` |
| Null values | map values may be `null`, keys may not; a mapping to `null` counts as kept: `getOrDefault` returns it, `putIfAbsent`/`computeIfAbsent` return it without writing or calling the function, `computeIfPresent`/`merge`/`replace` see it, `remove(K, V)` matches it |
| Equality | family-wide content equality: pairwise `equals` over index-aligned positions in each container's own order, so any implementation or view with the same content in that order is equal and a set is never equal to a `TreeSet` with the same content; `equals` is final in the shared base |
| Hash | the seeded 31-combination `h = 1; h = 31*h + item hash` - the set per element, the map key then value; the empty container hashes `1`; computed per call while mutable, cached per instance once frozen, every view included; `hashCode` is final in the shared base |
| Iterator | an index cursor, not fail-fast; `remove()` on a frozen container throws `UnsupportedOperationException` before any `lastRet` check, otherwise before `next()` or twice it throws `IllegalStateException`; map entries are snapshots |

## com.v7878.collections.IndexedSet

`public sealed interface IndexedSet<E extends Comparable<? super E>> extends Iterable<E> permits AbstractIndexedSet`

**Methods**

| Signature | Note |
|---|---|
| `public static <E extends Comparable<? super E>> IndexedSet<E> empty()` | the shared frozen empty set |
| `public abstract IndexedSet<E> freeze()` | |
| `public abstract IndexedSet<E> duplicate()` | |
| `public abstract int size()` | |
| `public abstract boolean isEmpty()` | |
| `public abstract E get(int index)` | |
| `public abstract int indexOf(E element)` | `~(insertion point)` when absent |
| `public abstract boolean contains(E element)` | by order |
| `public abstract boolean containsExactly(E element)` | by order plus `equals` on the found element |
| `public abstract boolean containsAll(Iterable<?> elements)` | every argument order kept here |
| `public abstract boolean add(E element)` | `false` keeps the existing element on an order collision |
| `public abstract boolean append(E element)` | skips the search when the element sorts above the last |
| `public abstract boolean addAll(Iterable<? extends E> elements)` | keep-first; a `null` argument is a no-op |
| `public abstract void replaceAll(Iterable<? extends E> elements)` | add-or-replace, the last of one order wins; a `null` argument is a no-op |
| `public abstract E remove(E element)` | the removed element, or `null` when the order was absent |
| `public abstract boolean removeExactly(E element)` | removes only an `equals` match |
| `public abstract boolean removeAll(Iterable<?> elements)` | by order only |
| `public abstract boolean retainAll(Iterable<?> elements)` | keeps the orders of the argument, by order only |
| `public abstract boolean removeRange(E fromElement, E toElement)` | `[from, to)` in order; inverted bounds remove nothing |
| `public abstract boolean removeRange(E fromElement, boolean fromInclusive, E toElement, boolean toInclusive)` | each bound included exactly when its flag is set |
| `public abstract boolean removeRange(ToIntFunction<? super E> fromComparison, ToIntFunction<? super E> toComparison)` | `[from-target, to-target)` |
| `public abstract boolean removeRange(ToIntFunction<? super E> fromComparison, boolean fromInclusive, ToIntFunction<? super E> toComparison, boolean toInclusive)` | |
| `public default boolean removeIf(Predicate<? super E> filter)` | over the iterator, so a frozen set throws |
| `public abstract E removeAt(int index)` | the removed element |
| `public abstract boolean removeAtRange(int fromIndex, int toIndex)` | `true` for a non-empty range |
| `public abstract void clear()` | |
| `public abstract E pollFirst()` | `null` when empty |
| `public abstract E pollLast()` | |
| `public abstract E first()` | `NoSuchElementException` when empty |
| `public abstract E last()` | |
| `public abstract E lower(E element)` | greatest element sorting strictly before |
| `public abstract E floor(E element)` | greatest element not sorting after |
| `public abstract E ceiling(E element)` | least element not sorting before |
| `public abstract E higher(E element)` | least element sorting strictly after |
| `public abstract E find(ToIntFunction<? super E> comparison)` | the exact match or `null` |
| `public abstract int findIndex(ToIntFunction<? super E> comparison)` | `~(insertion point)` when absent |
| `public abstract int lowerBound(ToIntFunction<? super E> comparison)` | first index not sorting before the target; `size()` past the end |
| `public abstract int upperBound(ToIntFunction<? super E> comparison)` | first index sorting after the target; `size()` past the end |
| `public abstract E lower(ToIntFunction<? super E> comparison)` | greatest element sorting strictly before the target |
| `public abstract E floor(ToIntFunction<? super E> comparison)` | greatest element not sorting after the target |
| `public abstract E ceiling(ToIntFunction<? super E> comparison)` | least element not sorting before the target |
| `public abstract E higher(ToIntFunction<? super E> comparison)` | least element sorting strictly after the target |
| `public abstract IndexedSet<E> subSet(int fromIndex, int toIndex)` | window; with `E == Integer` int literals resolve here, not to `subSet(E, E)` - box the arguments for the element form |
| `public abstract IndexedSet<E> subSet(E fromElement, boolean fromInclusive, E toElement, boolean toInclusive)` | `from > to` throws `IllegalArgumentException` |
| `public abstract IndexedSet<E> headSet(E toElement, boolean inclusive)` | |
| `public abstract IndexedSet<E> tailSet(E fromElement, boolean inclusive)` | |
| `public abstract IndexedSet<E> subSet(E fromElement, E toElement)` | `[from, to)` |
| `public abstract IndexedSet<E> headSet(E toElement)` | strictly below |
| `public abstract IndexedSet<E> tailSet(E fromElement)` | from the element up, target included |
| `public abstract IndexedSet<E> subSet(ToIntFunction<? super E> fromComparison, ToIntFunction<? super E> toComparison)` | from-target included, to-target excluded; empty when the from-target sorts after the to-target |
| `public abstract IndexedSet<E> headSet(ToIntFunction<? super E> toComparison)` | strictly before the target |
| `public abstract IndexedSet<E> tailSet(ToIntFunction<? super E> fromComparison)` | target included |
| `public default Object[] toArray()` | iteration order |
| `public default <T> T[] toArray(T[] a)` | JDK contract: fits or `null`-terminates a longer one, a shorter one is replaced |
| `public default <T> T[] toArray(IntFunction<T[]> generator)` | the array `generator` builds for this size |
| `public default Stream<E> stream()` | sequential, iteration order |
| `public default Stream<E> parallelStream()` | |
| `public abstract Spliterator<E> spliterator()` | `ORDERED`, `SORTED`, `DISTINCT`, `NONNULL`, plus `IMMUTABLE` while frozen |
| `public abstract Iterator<E> descendingIterator()` | |
| `public abstract IndexedSet<E> descendingSet()` | reversed presentation; every operation delegates with the directions swapped, and mutations reach this set |

## com.v7878.collections.IndexedMap

`public sealed interface IndexedMap<K extends Comparable<? super K>, V> extends Iterable<Entry<K, V>> permits AbstractIndexedMap`

Invariant: there is no `get(int)` - `get(K)` takes the key, so with `K == Integer` an `int`
argument autoboxes into a key lookup.

**Methods**

| Signature | Note |
|---|---|
| `public static <K extends Comparable<? super K>, V> IndexedMap<K, V> empty()` | the shared frozen empty map |
| `public abstract IndexedMap<K, V> freeze()` | |
| `public abstract IndexedMap<K, V> duplicate()` | |
| `public abstract int size()` | |
| `public default boolean isEmpty()` | |
| `public abstract int indexOfKey(K key)` | `~(insertion point)` when absent |
| `public abstract boolean containsKey(K key)` | by order |
| `public abstract boolean containsKeyExactly(K key)` | by order plus `equals` on the found key |
| `public abstract V get(K key)` | |
| `public abstract V getOrDefault(K key, V defaultValue)` | the default only when the order is absent; a kept `null` value is returned |
| `public abstract K keyAt(int index)` | |
| `public abstract V valueAt(int index)` | |
| `public abstract Entry<K, V> entryAt(int index)` | immutable snapshot |
| `public abstract boolean containsValue(Object value)` | `equals` over the window |
| `public abstract V put(K key, V value)` | |
| `public abstract V append(K key, V value)` | skips the search when the key sorts above the last |
| `public abstract V putIfAbsent(K key, V value)` | returns the kept value for any present order, `null` included, and writes only for an absent one |
| `public abstract boolean replace(K key, V value)` | writes only when the order is kept |
| `public abstract boolean replace(K key, V oldValue, V newValue)` | writes only when the kept value equals `oldValue` |
| `public abstract V computeIfAbsent(K key, Function<? super K, ? extends V> mappingFunction)` | the function runs only for an absent order; a `null` result leaves the order absent |
| `public abstract V computeIfPresent(K key, BiFunction<? super K, ? super V, ? extends V> remappingFunction)` | the function sees the kept value, `null` included; a `null` result removes the pair |
| `public abstract V compute(K key, BiFunction<? super K, ? super V, ? extends V> remappingFunction)` | the function runs on every path; a `null` result removes the pair or leaves the order absent |
| `public abstract V merge(K key, V value, BiFunction<? super V, ? super V, ? extends V> remappingFunction)` | an absent order starts from `value`, a kept one applies the function to the kept value; a `null` result removes the pair |
| `public abstract void putAll(Iterable<? extends Entry<K, V>> entries)` | per-entry `put`; a `null` argument is a no-op |
| `public abstract V remove(K key)` | the removed value, or `null` |
| `public abstract boolean remove(K key, V value)` | removes only when the kept value equals `value` |
| `public abstract V removeExactly(K key)` | removes only an `equals`-matching key |
| `public abstract boolean removeAll(Iterable<?> keys)` | by order only |
| `public abstract boolean retainAll(Iterable<?> keys)` | keeps the orders of the argument, by order only |
| `public abstract boolean removeRange(K fromKey, K toKey)` | `[from, to)` in key order; inverted bounds remove nothing |
| `public abstract boolean removeRange(K fromKey, boolean fromInclusive, K toKey, boolean toInclusive)` | each bound included exactly when its flag is set |
| `public abstract boolean removeRange(ToIntFunction<? super K> fromComparison, ToIntFunction<? super K> toComparison)` | `[from-target, to-target)` |
| `public abstract boolean removeRange(ToIntFunction<? super K> fromComparison, boolean fromInclusive, ToIntFunction<? super K> toComparison, boolean toInclusive)` | |
| `public abstract V removeAt(int index)` | the removed value; `null` when it was `null` |
| `public abstract boolean removeAtRange(int fromIndex, int toIndex)` | `true` for a non-empty range |
| `public abstract void clear()` | |
| `public abstract Entry<K, V> pollFirstEntry()` | `null` when empty |
| `public abstract Entry<K, V> pollLastEntry()` | |
| `public abstract K firstKey()` | `NoSuchElementException` when empty |
| `public abstract K lastKey()` | |
| `public abstract Entry<K, V> firstEntry()` | `null` when empty |
| `public abstract Entry<K, V> lastEntry()` | |
| `public abstract K lowerKey(K key)` | greatest key sorting strictly before |
| `public abstract K floorKey(K key)` | greatest key not sorting after |
| `public abstract K ceilingKey(K key)` | least key not sorting before |
| `public abstract K higherKey(K key)` | least key sorting strictly after |
| `public abstract Entry<K, V> lowerEntry(K key)` | |
| `public abstract Entry<K, V> floorEntry(K key)` | |
| `public abstract Entry<K, V> ceilingEntry(K key)` | |
| `public abstract Entry<K, V> higherEntry(K key)` | |
| `public abstract K findKey(ToIntFunction<? super K> comparison)` | the exact key or `null` |
| `public abstract int findKeyIndex(ToIntFunction<? super K> comparison)` | `~(insertion point)` when absent |
| `public abstract int lowerBound(ToIntFunction<? super K> comparison)` | first index not sorting before the target; `size()` past the end |
| `public abstract int upperBound(ToIntFunction<? super K> comparison)` | first index sorting after the target; `size()` past the end |
| `public abstract K lowerKey(ToIntFunction<? super K> comparison)` | greatest key sorting strictly before the target |
| `public abstract K floorKey(ToIntFunction<? super K> comparison)` | greatest key not sorting after the target |
| `public abstract K ceilingKey(ToIntFunction<? super K> comparison)` | least key not sorting before the target |
| `public abstract K higherKey(ToIntFunction<? super K> comparison)` | least key sorting strictly after the target |
| `public abstract IndexedMap<K, V> subMap(int fromIndex, int toIndex)` | window; with `K == Integer` int literals resolve here, not to `subMap(K, K)` - box the arguments for the key form |
| `public abstract IndexedMap<K, V> subMap(K fromKey, boolean fromInclusive, K toKey, boolean toInclusive)` | `from > to` throws `IllegalArgumentException` |
| `public abstract IndexedMap<K, V> headMap(K toKey, boolean inclusive)` | |
| `public abstract IndexedMap<K, V> tailMap(K fromKey, boolean inclusive)` | |
| `public abstract IndexedMap<K, V> subMap(K fromKey, K toKey)` | `[from, to)` |
| `public abstract IndexedMap<K, V> headMap(K toKey)` | strictly below |
| `public abstract IndexedMap<K, V> tailMap(K fromKey)` | from the key up, target included |
| `public abstract IndexedMap<K, V> subMap(ToIntFunction<? super K> fromComparison, ToIntFunction<? super K> toComparison)` | from-target included, to-target excluded; empty when the from-target sorts after the to-target |
| `public abstract IndexedMap<K, V> headMap(ToIntFunction<? super K> toComparison)` | strictly before the target |
| `public abstract IndexedMap<K, V> tailMap(ToIntFunction<? super K> fromComparison)` | target included |
| `public abstract Iterator<K> keyIterator()` | |
| `public abstract Iterator<K> descendingKeyIterator()` | |
| `public abstract Iterator<V> valueIterator()` | key order |
| `public abstract Iterator<Entry<K, V>> descendingEntryIterator()` | |
| `public default void forEach(BiConsumer<? super K, ? super V> action)` | key order |
| `public abstract IndexedMap<K, V> descendingMap()` | reversed presentation; every operation delegates with the directions swapped, and mutations reach this map |
| `public abstract IndexedSet<K> keySet()` | live read-only view in key order; its spliterator is `ORDERED`, `DISTINCT`, `NONNULL` and `SORTED` while ascending, plus `IMMUTABLE` while the parent is frozen, sized at creation |
| `public abstract IndexedSet<Entry<K, V>> entrySet()` | live read-only view; each element is a snapshot `Entry` ordered by key, the spliterator is the `keySet` one |
| `public abstract List<V> values()` | live read-only `java.util.List` in key order; its spliterator is `ORDERED`, plus `IMMUTABLE` while the parent is frozen, sized at creation |

### com.v7878.collections.IndexedMap.Entry

`public record Entry<K extends Comparable<? super K>, V>(K key, V value) implements Comparable<Entry<K, V>>`

Invariant: an immutable snapshot; equality covers key and value and ignores the producing map;
`compareTo` orders by key only, so the values do not participate; `value` may be `null`.

**Constructors**

| Signature | Note |
|---|---|
| `public Entry(K key, V value)` | |

**Methods**

| Signature | Note |
|---|---|
| `public K key()` | |
| `public V value()` | |
| `public int compareTo(Entry<K, V> other)` | key order; the values are ignored |
| `public final boolean equals(Object)` | |
| `public final int hashCode()` | |
| `public final String toString()` | `Entry[key=..., value=...]` |

## com.v7878.collections.ArrayIndexedSet

`public final class ArrayIndexedSet<E extends Comparable<? super E>> extends AbstractIndexedSet<E>`

Invariant: a sorted `Object[]` window; deletion is physical - a removal shifts the surviving tail
at once, so an index is valid only until the next mutation; a frozen set never mutates again and
its index-range windows share its array with no copying.

**Constructors**

| Signature | Note |
|---|---|
| `public ArrayIndexedSet()` | |
| `public ArrayIndexedSet(int initialCapacity)` | |
| `public ArrayIndexedSet(ArrayIndexedSet<E> other)` | always a writable copy of `other`'s window |

**Methods**

| Signature | Note |
|---|---|
| `public static <E extends Comparable<? super E>> ArrayIndexedSet<E> ofSorted(Object[] sorted)` | adopts the array as the backing store without copying, sorting or validation and freezes the result; the array must hold only `E` in ascending order with no comparison duplicates and must never be modified afterwards |
| `public ArrayIndexedSet<E> duplicate()` | |
| `public ArrayIndexedSet<E> freeze()` | |
| `public void ensureCapacity(int minCapacity)` | `UnsupportedOperationException` when frozen |
| `public boolean trimToSize()` | `UnsupportedOperationException` when frozen |
| `public int size()` | |
| `public boolean isEmpty()` | |
| `public E get(int index)` | |
| `public int indexOf(E element)` | `~(insertion point)` when absent |
| `public boolean contains(E element)` | |
| `public boolean containsAll(Iterable<?> elements)` | |
| `public boolean containsExactly(E element)` | |
| `public boolean add(E element)` | `false` keeps the existing element on an order collision |
| `public boolean append(E element)` | above the last element (or an empty set) appends without a search |
| `public E remove(E element)` | the removed element, or `null` when the order was absent |
| `public boolean removeExactly(E element)` | |
| `public E removeAt(int index)` | the removed element |
| `public boolean removeAtRange(int fromIndex, int toIndex)` | `true` for a non-empty range |
| `public void clear()` | |
| `public boolean addAll(Iterable<? extends E> elements)` | an empty target adopts the content in one step - an `ArrayIndexedSet` argument's window as is, any other iterable sorted with the first of a colliding pair kept; a non-empty target adds element-wise |
| `public void replaceAll(Iterable<? extends E> elements)` | a key match overwrites the slot in place, a miss inserts |
| `public boolean removeAll(Iterable<?> elements)` | comparison-key merge, never the argument's `contains`: a `List` of order-equal but not `equals` elements removes them all the same |
| `public boolean retainAll(Iterable<?> elements)` | keeps exactly the elements whose order occurs in the argument |
| `public boolean removeRange(E fromElement, E toElement)` | |
| `public boolean removeRange(E fromElement, boolean fromInclusive, E toElement, boolean toInclusive)` | |
| `public boolean removeRange(ToIntFunction<? super E> fromComparison, ToIntFunction<? super E> toComparison)` | |
| `public boolean removeRange(ToIntFunction<? super E> fromComparison, boolean fromInclusive, ToIntFunction<? super E> toComparison, boolean toInclusive)` | |
| `public E first()` | `NoSuchElementException` when empty |
| `public E last()` | |
| `public E lower(E e)` | |
| `public E floor(E e)` | |
| `public E ceiling(E e)` | |
| `public E higher(E e)` | |
| `public E pollFirst()` | `null` when empty |
| `public E pollLast()` | |
| `public E find(ToIntFunction<? super E> comparison)` | |
| `public int findIndex(ToIntFunction<? super E> comparison)` | |
| `public int lowerBound(ToIntFunction<? super E> comparison)` | |
| `public int upperBound(ToIntFunction<? super E> comparison)` | |
| `public E lower(ToIntFunction<? super E> comparison)` | |
| `public E floor(ToIntFunction<? super E> comparison)` | |
| `public E ceiling(ToIntFunction<? super E> comparison)` | |
| `public E higher(ToIntFunction<? super E> comparison)` | |
| `public IndexedSet<E> subSet(int fromIndex, int toIndex)` | window |
| `public IndexedSet<E> subSet(E fromElement, boolean fromInclusive, E toElement, boolean toInclusive)` | |
| `public IndexedSet<E> headSet(E toElement, boolean inclusive)` | |
| `public IndexedSet<E> tailSet(E fromElement, boolean inclusive)` | |
| `public IndexedSet<E> subSet(E fromElement, E toElement)` | |
| `public IndexedSet<E> headSet(E toElement)` | |
| `public IndexedSet<E> tailSet(E fromElement)` | |
| `public IndexedSet<E> subSet(ToIntFunction<? super E> fromComparison, ToIntFunction<? super E> toComparison)` | |
| `public IndexedSet<E> headSet(ToIntFunction<? super E> toComparison)` | |
| `public IndexedSet<E> tailSet(ToIntFunction<? super E> fromComparison)` | |
| `public Iterator<E> iterator()` | index cursor, not fail-fast |
| `public Iterator<E> descendingIterator()` | |
| `public IndexedSet<E> descendingSet()` | the lens view: `first`/`last`, `lower`/`higher` and `floor`/`ceiling` swap in both the element and the unary forms, indices mirror through `size - 1 - i`, and `lowerBound`/`upperBound` map to `size - upperBound`/`size - lowerBound`; mutations reach this set |
| `public void forEach(Consumer<? super E> action)` | |
| `public Spliterator<E> spliterator()` | `ORDERED`, `SORTED`, `DISTINCT`, `NONNULL`, plus `IMMUTABLE` when frozen, sized at creation; the reversed view drops `SORTED` |
| `public Object[] toArray()` | |
| `public <T> T[] toArray(T[] a)` | |
| `public <T> T[] toArray(IntFunction<T[]> generator)` | |
| `public final int hashCode()` | the seeded 31-combination, cached once frozen; inherited from the package-private base |
| `public final boolean equals(Object)` | family-wide content equality, pairwise `equals` over index-aligned positions; inherited from the package-private base |
| `public final String toString()` | `[a, b]` in ascending order; inherited from the package-private base |

## com.v7878.collections.ArrayIndexedMap

`public final class ArrayIndexedMap<K extends Comparable<? super K>, V> extends AbstractIndexedMap<K, V>`

Invariant: sorted parallel key and value arrays; deletion is physical, so an index is valid only
until the next mutation; a frozen map never mutates again and its index-range windows share its
arrays with no copying.

**Constructors**

| Signature | Note |
|---|---|
| `public ArrayIndexedMap()` | |
| `public ArrayIndexedMap(int initialCapacity)` | |
| `public ArrayIndexedMap(ArrayIndexedMap<K, V> other)` | always a writable copy of `other`'s window |

**Methods**

| Signature | Note |
|---|---|
| `public ArrayIndexedMap<K, V> duplicate()` | |
| `public ArrayIndexedMap<K, V> freeze()` | |
| `public void ensureCapacity(int minCapacity)` | `UnsupportedOperationException` when frozen |
| `public boolean trimToSize()` | `UnsupportedOperationException` when frozen |
| `public int size()` | |
| `public boolean isEmpty()` | |
| `public int indexOfKey(K key)` | `~(insertion point)` when absent |
| `public boolean containsKey(K key)` | |
| `public boolean containsKeyExactly(K key)` | |
| `public V get(K key)` | |
| `public V getOrDefault(K key, V defaultValue)` | |
| `public K keyAt(int index)` | |
| `public V valueAt(int index)` | |
| `public Entry<K, V> entryAt(int index)` | immutable snapshot |
| `public boolean containsValue(Object value)` | |
| `public V put(K key, V value)` | |
| `public V append(K key, V value)` | above the last key (or an empty map) appends without a search |
| `public void putAll(Iterable<? extends Entry<K, V>> entries)` | |
| `public V putIfAbsent(K key, V value)` | |
| `public boolean replace(K key, V value)` | |
| `public boolean replace(K key, V oldValue, V newValue)` | |
| `public V computeIfAbsent(K key, Function<? super K, ? extends V> mappingFunction)` | |
| `public V computeIfPresent(K key, BiFunction<? super K, ? super V, ? extends V> remappingFunction)` | |
| `public V compute(K key, BiFunction<? super K, ? super V, ? extends V> remappingFunction)` | checks writability first |
| `public V merge(K key, V value, BiFunction<? super V, ? super V, ? extends V> remappingFunction)` | checks writability first |
| `public V remove(K key)` | |
| `public boolean remove(K key, V value)` | |
| `public V removeExactly(K key)` | |
| `public boolean removeAll(Iterable<?> keys)` | |
| `public boolean retainAll(Iterable<?> keys)` | |
| `public boolean removeRange(K fromKey, K toKey)` | |
| `public boolean removeRange(K fromKey, boolean fromInclusive, K toKey, boolean toInclusive)` | |
| `public boolean removeRange(ToIntFunction<? super K> fromComparison, ToIntFunction<? super K> toComparison)` | |
| `public boolean removeRange(ToIntFunction<? super K> fromComparison, boolean fromInclusive, ToIntFunction<? super K> toComparison, boolean toInclusive)` | |
| `public V removeAt(int index)` | the removed value |
| `public boolean removeAtRange(int fromIndex, int toIndex)` | `true` for a non-empty range |
| `public void clear()` | |
| `public Entry<K, V> pollFirstEntry()` | `null` when empty |
| `public Entry<K, V> pollLastEntry()` | |
| `public K firstKey()` | `NoSuchElementException` when empty |
| `public K lastKey()` | |
| `public Entry<K, V> firstEntry()` | `null` when empty |
| `public Entry<K, V> lastEntry()` | |
| `public Entry<K, V> lowerEntry(K key)` | |
| `public Entry<K, V> floorEntry(K key)` | |
| `public Entry<K, V> ceilingEntry(K key)` | |
| `public Entry<K, V> higherEntry(K key)` | |
| `public K lowerKey(K key)` | |
| `public K floorKey(K key)` | |
| `public K ceilingKey(K key)` | |
| `public K higherKey(K key)` | |
| `public K findKey(ToIntFunction<? super K> comparison)` | |
| `public int findKeyIndex(ToIntFunction<? super K> comparison)` | |
| `public int lowerBound(ToIntFunction<? super K> comparison)` | |
| `public int upperBound(ToIntFunction<? super K> comparison)` | |
| `public K lowerKey(ToIntFunction<? super K> comparison)` | |
| `public K floorKey(ToIntFunction<? super K> comparison)` | |
| `public K ceilingKey(ToIntFunction<? super K> comparison)` | |
| `public K higherKey(ToIntFunction<? super K> comparison)` | |
| `public ArrayIndexedMap<K, V> subMap(int fromIndex, int toIndex)` | window |
| `public ArrayIndexedMap<K, V> subMap(K fromKey, boolean fromInclusive, K toKey, boolean toInclusive)` | |
| `public ArrayIndexedMap<K, V> headMap(K toKey, boolean inclusive)` | |
| `public ArrayIndexedMap<K, V> tailMap(K fromKey, boolean inclusive)` | |
| `public ArrayIndexedMap<K, V> subMap(K fromKey, K toKey)` | |
| `public ArrayIndexedMap<K, V> headMap(K toKey)` | |
| `public ArrayIndexedMap<K, V> tailMap(K fromKey)` | |
| `public ArrayIndexedMap<K, V> subMap(ToIntFunction<? super K> fromComparison, ToIntFunction<? super K> toComparison)` | |
| `public ArrayIndexedMap<K, V> headMap(ToIntFunction<? super K> toComparison)` | |
| `public ArrayIndexedMap<K, V> tailMap(ToIntFunction<? super K> fromComparison)` | |
| `public Iterator<Entry<K, V>> iterator()` | index cursor, not fail-fast |
| `public void forEach(BiConsumer<? super K, ? super V> action)` | walks the window without entry snapshots |
| `public Iterator<Entry<K, V>> descendingEntryIterator()` | |
| `public Iterator<K> keyIterator()` | |
| `public Iterator<K> descendingKeyIterator()` | |
| `public Iterator<V> valueIterator()` | |
| `public IndexedMap<K, V> descendingMap()` | the lens view: `first`/`last`, `lower`/`higher` and `floor`/`ceiling` swap in both the key and the unary forms, indices mirror through `size - 1 - i`, and `lowerBound`/`upperBound` map to `size - upperBound`/`size - lowerBound`; mutations reach this map |
| `public IndexedSet<K> keySet()` | live read-only view in key order |
| `public IndexedSet<Entry<K, V>> entrySet()` | live read-only view; each element is a snapshot `Entry` ordered by key |
| `public List<V> values()` | live read-only `java.util.List` in key order |
| `public final int hashCode()` | the seeded 31-combination, key then value, cached once frozen; inherited from the package-private base |
| `public final boolean equals(Object)` | family-wide content equality, pairwise `equals` over index-aligned positions; inherited from the package-private base |
| `public final String toString()` | `{a=1, b=2}` in ascending key order; inherited from the package-private base |

## int/long container contract

| Aspect | Contract |
|---|---|
| Order | keys or elements ascend; index `0` is smallest, `size() - 1` largest; iterators, arrays, `stream()`, `toString()` and every `...At` follow |
| `~insertion_point` | `indexOfKey`/`indexOf` return the index or `~(insertion point)` as `Arrays.binarySearch`; `~result` is where the key would go (`size()` past the end) |
| Bounds | every index accessor checks `0 <= index < size()` (`Objects.checkIndex`) and throws `IndexOutOfBoundsException`; ranges are half-open: `from == to` is a no-op, an inverted key/value range is a no-op returning `false`, an inverted index range throws `IndexOutOfBoundsException` |
| Changed | `removeRange`, `addRange`, `removeAtRange` and the set `addAll` overloads return `true` only when something was actually inserted or removed |
| Empty | `firstKey`, `lastKey`, `firstValue`, `lastValue`, `firstEntry`, `lastEntry`, `first`, `last` throw `NoSuchElementException` |
| Null | maps allow `null` values, so a stored `null` and an absent key both read `null`; `get(key, default)` separates them only for a non-null default; a stored `null` counts as present for `contains`, `putIfAbsent` and `computeIfAbsent`; sets hold no `null`; a null `putAll`/`addAll` throws `NullPointerException` |
| Freeze | `freeze()` trims, seals and returns `this`; mutators then throw `UnsupportedOperationException`, readers still work; idempotent |
| Lazy RO | on a frozen map `replace`, `putIfAbsent` and `computeIfAbsent` with a kept key read quietly and never throw, and every write path checks writability before the mapper runs |
| Copy | `duplicate()` returns `this` when frozen and a writable copy when mutable; the copy constructor always yields a writable copy; no array sharing |
| Equality | positional and class-bound: same keys or elements in order with the same values; never equal to a `HashMap`/`HashSet` |
| Hash | map: `h = 31*h + key`, then `h = 31*h + Objects.hashCode(value)`; set: `h = 31*h + value`; the seed is `1`, so the empty container hashes `1` and `IntSet{0}` hashes `31`; `long` variants fold through `Long.hashCode`; `computeHashCode()` is the formula, `hashCode()` caches it once frozen |
| Iterator | an index cursor, not fail-fast; `next()` past the end throws `NoSuchElementException`; on a frozen container `remove()` throws `UnsupportedOperationException` before any `lastRet` check, otherwise before `next()` or twice it throws `IllegalStateException`; entries are snapshots |

## com.v7878.collections.IntMap

`public final class IntMap<E> implements Iterable<IntMap.Entry<E>>`

Invariant: the live region `0 .. size - 1` strictly ascends with no duplicate keys;
`values.length == keys.length`; a removal leaves a marker until the next compacting call.

**Constructors**

| Signature | Note |
|---|---|
| `public IntMap()` | |
| `public IntMap(int capacity)` | |
| `public IntMap(IntMap<E> other)` | |

**Methods**

| Signature | Note |
|---|---|
| `public static <T> IntMap<T> empty()` | |
| `public IntMap<E> duplicate()` | |
| `public IntMap<E> freeze()` | |
| `public void ensureCapacity(int min_capacity)` | |
| `public boolean trimToSize()` | |
| `public void clear()` | |
| `public int size()` | compacts tombstones |
| `public boolean isEmpty()` | |
| `public int indexOfKey(int key)` | `~(insertion point)` when absent |
| `public boolean contains(int key)` | a stored `null` value counts as present |
| `public E get(int key)` | |
| `public E get(int key, E valueIfKeyNotFound)` | |
| `public E put(int key, E value)` | |
| `public E append(int key, E value)` | a key above the last (or an empty map) appends without a search; otherwise `put` |
| `public void putAll(IntMap<? extends E> other)` | |
| `public E replace(int key, E value)` | writes only when the key is mapped; a removed key is unmapped |
| `public E putIfAbsent(int key, E value)` | inserts only when absent; a stored `null` counts as present and is returned |
| `public E computeIfAbsent(int key, IntFunction<? extends E> mapper)` | mapper at most once; a `null` result is stored, unlike `java.util.Map` |
| `public E remove(int key)` | |
| `public E removeAt(int index)` | the removed value; `null` when it was `null` |
| `public boolean removeRange(int from_key, int to_key)` | half-open on keys; `true` only when a live pair was in range |
| `public boolean removeAtRange(int from_index, int to_index)` | `true` for any non-empty range |
| `public int keyAt(int index)` | |
| `public int firstKey()` | |
| `public int lastKey()` | |
| `public int[] keysArray()` | |
| `public IntSet keysSet()` | independent mutable copy |
| `public E valueAt(int index)` | |
| `public E firstValue()` | |
| `public E lastValue()` | |
| `public E setValueAt(int index, E value)` | |
| `public <T> T[] valuesArray(IntFunction<T[]> factory)` | short array fails in the copy |
| `public Object[] valuesArray()` | |
| `public IntMap.Entry<E> entryAt(int index)` | |
| `public IntMap.Entry<E> firstEntry()` | |
| `public IntMap.Entry<E> lastEntry()` | |
| `public int indexOfValue(E value)` | identity `==`, else `-1` |
| `public int indexOfValueByValue(E value)` | `Objects.equals`, else `-1` |
| `public String toString()` | |
| `public boolean contentEquals(IntMap<?> other)` | |
| `public boolean equals(Object)` | |
| `public int computeHashCode()` | the positional formula `hashCode()` caches once frozen |
| `public int hashCode()` | |
| `public Iterator<IntMap.Entry<E>> iterator()` | |

### com.v7878.collections.IntMap.Entry

`public record Entry<T>(int key, T value)`

Invariant: an immutable snapshot; equality ignores the producing map; `value` may be `null`.

**Constructors**

| Signature | Note |
|---|---|
| `public Entry(int key, T value)` | |

**Methods**

| Signature | Note |
|---|---|
| `public int key()` | |
| `public T value()` | |
| `public final boolean equals(Object)` | |
| `public final int hashCode()` | |
| `public final String toString()` | `Entry[key=..., value=...]` |

## com.v7878.collections.IntSet

`public final class IntSet implements Iterable<Integer>`

Invariant: the live region strictly ascends with no gaps or markers; every removal shifts the tail,
so slots at or beyond `size` are unreachable stale numbers.

**Constructors**

| Signature | Note |
|---|---|
| `public IntSet()` | |
| `public IntSet(int initialCapacity)` | |
| `public IntSet(IntSet other)` | |

**Methods**

| Signature | Note |
|---|---|
| `public static IntSet empty()` | |
| `public IntSet duplicate()` | |
| `public IntSet freeze()` | |
| `public void ensureCapacity(int minCapacity)` | |
| `public boolean trimToSize()` | |
| `public void clear()` | |
| `public int size()` | |
| `public boolean isEmpty()` | |
| `public int indexOf(int value)` | `~(insertion point)` when absent |
| `public boolean contains(int value)` | |
| `public boolean add(int value)` | `true` when absent |
| `public boolean addRange(int from_value, int to_value)` | half-open on values; a range no array could hold throws `OutOfMemoryError` before any mutation |
| `public boolean addAll(IntSet other)` | `true` when at least one value was inserted |
| `public boolean addAll(int[] other)` | `true` when at least one value was inserted |
| `public boolean remove(int value)` | shifts the tail at once |
| `public void removeAt(int index)` | |
| `public boolean removeRange(int from_value, int to_value)` | half-open on values; shifts the tail at once |
| `public boolean removeAtRange(int from_index, int to_index)` | `true` for any non-empty range |
| `public int at(int index)` | |
| `public int first()` | |
| `public int last()` | |
| `public int[] toArray()` | |
| `public IntStream stream()` | bound to the array at call time |
| `public String toString()` | |
| `public boolean contentEquals(IntSet other)` | |
| `public boolean equals(Object)` | |
| `public int computeHashCode()` | the positional formula `hashCode()` caches once frozen |
| `public int hashCode()` | |
| `public Iterator<Integer> iterator()` | |

## com.v7878.collections.LongMap

`public final class LongMap<E> implements Iterable<LongMap.Entry<E>>`

Invariant: keys ascend in signed `long` order, so a key with the high bit set sorts first; storage
and index rules are `IntMap`'s.

**Constructors**

| Signature | Note |
|---|---|
| `public LongMap()` | |
| `public LongMap(int capacity)` | |
| `public LongMap(LongMap<E> other)` | |

**Methods**

| Signature | Note |
|---|---|
| `public static <T> LongMap<T> empty()` | |
| `public LongMap<E> duplicate()` | |
| `public LongMap<E> freeze()` | |
| `public void ensureCapacity(int min_capacity)` | |
| `public boolean trimToSize()` | |
| `public void clear()` | |
| `public int size()` | compacts tombstones |
| `public boolean isEmpty()` | |
| `public int indexOfKey(long key)` | `~(insertion point)` when absent |
| `public boolean contains(long key)` | a stored `null` value counts as present |
| `public E get(long key)` | |
| `public E get(long key, E valueIfKeyNotFound)` | |
| `public E put(long key, E value)` | |
| `public E append(long key, E value)` | a key above the last (or an empty map) appends without a search; otherwise `put` |
| `public void putAll(LongMap<? extends E> other)` | |
| `public E replace(long key, E value)` | writes only when the key is mapped; a removed key is unmapped |
| `public E putIfAbsent(long key, E value)` | inserts only when absent; a stored `null` counts as present and is returned |
| `public E computeIfAbsent(long key, LongFunction<? extends E> mapper)` | mapper at most once; a `null` result is stored, unlike `java.util.Map` |
| `public E remove(long key)` | |
| `public E removeAt(int index)` | the removed value; `null` when it was `null` |
| `public boolean removeRange(long from_key, long to_key)` | half-open on keys; `true` only when a live pair was in range |
| `public boolean removeAtRange(int from_index, int to_index)` | `true` for any non-empty range |
| `public long keyAt(int index)` | |
| `public long firstKey()` | |
| `public long lastKey()` | |
| `public long[] keysArray()` | |
| `public LongSet keysSet()` | independent mutable copy |
| `public E valueAt(int index)` | |
| `public E firstValue()` | |
| `public E lastValue()` | |
| `public E setValueAt(int index, E value)` | |
| `public <T> T[] valuesArray(IntFunction<T[]> factory)` | short array fails in the copy |
| `public Object[] valuesArray()` | |
| `public LongMap.Entry<E> entryAt(int index)` | |
| `public LongMap.Entry<E> firstEntry()` | |
| `public LongMap.Entry<E> lastEntry()` | |
| `public int indexOfValue(E value)` | identity `==`, else `-1` |
| `public int indexOfValueByValue(E value)` | `Objects.equals`, else `-1` |
| `public String toString()` | |
| `public boolean contentEquals(LongMap<?> other)` | |
| `public boolean equals(Object)` | |
| `public int computeHashCode()` | the positional formula `hashCode()` caches once frozen |
| `public int hashCode()` | |
| `public Iterator<LongMap.Entry<E>> iterator()` | |

### com.v7878.collections.LongMap.Entry

`public record Entry<T>(long key, T value)`

Invariant: an immutable snapshot; equality ignores the producing map; `value` may be `null`.

**Constructors**

| Signature | Note |
|---|---|
| `public Entry(long key, T value)` | |

**Methods**

| Signature | Note |
|---|---|
| `public long key()` | |
| `public T value()` | |
| `public final boolean equals(Object)` | |
| `public final int hashCode()` | |
| `public final String toString()` | `Entry[key=..., value=...]` |

## com.v7878.collections.LongSet

`public final class LongSet implements Iterable<Long>`

Invariant: values ascend in signed `long` order; deletion is physical, so an index is valid only
until the next mutation.

**Constructors**

| Signature | Note |
|---|---|
| `public LongSet()` | |
| `public LongSet(int initialCapacity)` | |
| `public LongSet(LongSet other)` | |

**Methods**

| Signature | Note |
|---|---|
| `public static LongSet empty()` | |
| `public LongSet duplicate()` | |
| `public LongSet freeze()` | |
| `public void ensureCapacity(int minCapacity)` | |
| `public boolean trimToSize()` | |
| `public void clear()` | |
| `public int size()` | |
| `public boolean isEmpty()` | |
| `public int indexOf(long value)` | `~(insertion point)` when absent |
| `public boolean contains(long value)` | |
| `public boolean add(long value)` | `true` when absent |
| `public boolean addRange(long from_value, long to_value)` | half-open on values; a range no array could hold throws `OutOfMemoryError` before any mutation |
| `public boolean addAll(LongSet other)` | `true` when at least one value was inserted |
| `public boolean addAll(long[] other)` | `true` when at least one value was inserted |
| `public boolean remove(long value)` | shifts the tail at once |
| `public void removeAt(int index)` | |
| `public boolean removeRange(long from_value, long to_value)` | half-open on values; shifts the tail at once |
| `public boolean removeAtRange(int from_index, int to_index)` | `true` for any non-empty range |
| `public long at(int index)` | |
| `public long first()` | |
| `public long last()` | |
| `public long[] toArray()` | |
| `public LongStream stream()` | bound to the array at call time |
| `public String toString()` | |
| `public boolean contentEquals(LongSet other)` | |
| `public boolean equals(Object)` | |
| `public int computeHashCode()` | the positional formula `hashCode()` caches once frozen |
| `public int hashCode()` | |
| `public Iterator<Long> iterator()` | |

## Tombstone versus physical deletion

| | maps | sets |
|---|---|---|
| a removal writes | a deleted marker in the value slot | a shift of the surviving tail |
| visible to readers | `get`/`contains` read a removed key as absent; the pair leaves the array on the next compacting call (`size()`, `indexOfKey`, an index accessor, iteration) | during the `remove` call |
| `size()` | compacts pending tombstones | plain field read |
| `trimToSize()`/`freeze()` | compacts, then shrinks | shrinks |

The marker is never returned and never survives a frozen map. A `put`, `putIfAbsent` or
`computeIfAbsent` whose key lands on a tombstoned slot revives it in place, keeping the keys
ascending. The trap is a repeated index:
`removeAt(1)` twice on `{0, 1, 2, 3}` leaves `{0, 3}`, because the second call compacts first and
removes the element that moved into index 1; remove a run from the highest index down, or call
`removeAtRange` once.

## Index invalidation

An index is valid only until the next call. A `put`/`add` shifts the tail right at the insertion
point, so later indexes grow by one; replacing an existing value keeps the index; a removal shifts
left or leaves a tombstone for the next compacting call. Re-derive with `indexOfKey`/`indexOf`.

## Which one to choose

| Need | Use |
|---|---|
| `Comparable` elements or keys, model-style sets and maps | `IndexedSet` / `IndexedMap` (implementation `ArrayIndexedSet` / `ArrayIndexedMap`) |
| `int` key that carries a value | `IntMap<E>` |
| `int` values only, no payload | `IntSet` |
| key or value wider than 32 bits, packed pair, content hash | `LongMap<E>` / `LongSet` |
| ascending traversal plus positional access | any of them (`iterator()`, `...At`) |
| a `java.util.Map`/`Set` for another API | no container implements one; export through `toArray()`/`stream()` (indexed) or `keysArray()`/`toArray()` (primitive) and build one |

## Recipe: indexed set search and window

```java
ArrayIndexedSet<String> tags = new ArrayIndexedSet<>();
tags.append("bb");
tags.append("aa");
tags.append("ab");
System.out.println(tags);                                    // [aa, ab, bb]
System.out.println(tags.remove("aa"));                       // aa, the removed occupant
System.out.println(tags.containsAll(List.of("bb", "zz")));   // false - no order of zz kept
System.out.println(tags.findIndex(t -> t.compareTo("ab")));  // 0
System.out.println(tags.floor(t -> t.compareTo("az")));      // ab
IndexedSet<String> tail = tags.freeze().subSet(1, 2);
System.out.println(tail);                                    // [bb]
System.out.println(tags.descendingSet().first());            // bb, the largest
```

## Recipe: address index with floor and ceiling

```java
IntMap<String> labels = new IntMap<>();
labels.append(0x0000, "entry");
labels.append(0x0004, "loop");
labels.append(0x0010, "exit");

int probe = 0x0006;
int index = labels.indexOfKey(probe);
int floor = index >= 0 ? index : ~index - 1;
int ceiling = index >= 0 ? index : ~index;
System.out.println(labels.valueAt(floor));        // loop
System.out.println(ceiling < labels.size() ? labels.valueAt(ceiling) : "<none>"); // exit
System.out.println(labels.get(probe, "<branch target>")); // <branch target>
labels.freeze();
```

## Recipe: register set and removal while iterating

```java
IntSet registers = new IntSet();
registers.addAll(new int[]{3, 1, 2, 1});
registers.addAll(new int[]{0, 4});
System.out.println(registers);                    // {0, 1, 2, 3, 4}

IntSet wide = new IntSet(registers);
wide.removeAtRange(1, 3);
System.out.println(wide);                         // {0, 3, 4}

Iterator<Integer> it = registers.iterator();
while (it.hasNext()) {
    if (it.next() >= 3) {
        it.remove();
    }
}
registers.freeze();
System.out.println(registers);                    // {0, 1, 2}
```

Up: [SKILL.md](../SKILL.md)

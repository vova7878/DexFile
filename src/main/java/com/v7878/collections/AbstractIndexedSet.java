package com.v7878.collections;

import static com.v7878.collections.ArrayIndexedMap.MapSetView;
import static com.v7878.collections.ArrayIndexedSet.ReversedSetView;

import java.util.Objects;
import java.util.StringJoiner;

/* package */ abstract sealed class AbstractIndexedSet<E extends Comparable<? super E>>
        implements IndexedSet<E> permits ArrayIndexedSet, ReversedSetView, MapSetView {
    @Override
    public final String toString() {
        if (size() == 0) {
            return "[]";
        }
        var join = new StringJoiner(", ", "[", "]");
        for (var e : this) {
            join.add(e.toString());
        }
        return join.toString();
    }

    @Override
    public boolean contains(E element) {
        Objects.requireNonNull(element);
        return indexOf(element) >= 0;
    }
}

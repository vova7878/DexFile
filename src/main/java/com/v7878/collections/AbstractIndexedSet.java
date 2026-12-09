package com.v7878.collections;

import static com.v7878.collections.ArrayIndexedMap.MapSetView;
import static com.v7878.collections.ArrayIndexedSet.ReversedSetView;

import com.v7878.dex.util.HashUtils;

import java.util.Objects;
import java.util.StringJoiner;

/* package */ abstract sealed class AbstractIndexedSet<E extends Comparable<? super E>>
        implements IndexedSet<E> permits ArrayIndexedSet, ReversedSetView, MapSetView {
    private transient int hash = HashUtils.NO_HASH;

    // view support: the concrete container's frozen state
    abstract boolean isFrozen();

    abstract E elementAt(int index);

    @Override
    public boolean contains(E element) {
        Objects.requireNonNull(element);
        return indexOf(element) >= 0;
    }

    @Override
    public final boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof AbstractIndexedSet<?> other)) {
            return false;
        }
        var size = size();
        if (size != other.size()) {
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
    public final int hashCode() {
        int h = hash;
        if (h == HashUtils.NO_HASH) {
            h = HashUtils.replaceZero(computeHashCode());
        }
        if (isFrozen()) hash = h;
        return h;
    }

    private int computeHashCode() {
        int h = 1;
        int n = size();
        for (int i = 0; i < n; i++) {
            h = 31 * h + Objects.hashCode(elementAt(i));
        }
        return h;
    }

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
}

package com.v7878.collections;

import static com.v7878.collections.ArrayIndexedMap.DescendingMapView;

import com.v7878.dex.util.HashUtils;

import java.util.Objects;
import java.util.StringJoiner;

/* package */ abstract sealed class AbstractIndexedMap<K extends Comparable<? super K>, V>
        implements IndexedMap<K, V> permits ArrayIndexedMap, DescendingMapView {
    private transient int hash = HashUtils.NO_HASH;

    abstract boolean isFrozen();

    abstract K keyElementAt(int index);

    abstract V valueElementAt(int index);

    @Override
    public final boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof AbstractIndexedMap<?, ?> other)) {
            return false;
        }
        var size = size();
        if (size != other.size()) {
            return false;
        }
        for (int i = 0; i < size; i++) {
            if (!Objects.equals(keyElementAt(i), other.keyElementAt(i))
                    || !Objects.equals(valueElementAt(i), other.valueElementAt(i))) {
                return false;
            }
        }
        return true;
    }

    @Override
    public final int hashCode() {
        if (hash != HashUtils.NO_HASH) {
            return hash;
        }
        int result = HashUtils.replaceZero(computeHashCode());
        if (isFrozen()) {
            hash = result;
        }
        return result;
    }

    private int computeHashCode() {
        int h = 1;
        int n = size();
        for (int i = 0; i < n; i++) {
            var key = keyElementAt(i);
            var value = valueElementAt(i);
            h = 31 * h + Objects.hashCode(key);
            h = 31 * h + Objects.hashCode(value);
        }
        return h;
    }

    @Override
    public final String toString() {
        var size = size();
        if (size == 0) {
            return "{}";
        }
        var join = new StringJoiner(", ", "{", "}");
        forEach((key, value) -> join.add(key + "=" + (value == this ? "(this Map)" : value)));
        return join.toString();
    }
}

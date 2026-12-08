package com.v7878.collections;

import static com.v7878.collections.ArrayIndexedMap.DescendingMapView;

import java.util.StringJoiner;

/* package */ abstract sealed class AbstractIndexedMap<K extends Comparable<? super K>, V>
        implements IndexedMap<K, V> permits ArrayIndexedMap, DescendingMapView {

    // view support: the concrete container's frozen state
    abstract boolean isFrozen();

    @Override
    public final String toString() {
        var size = size();
        if (size == 0) {
            return "{}";
        }
        var join = new StringJoiner(", ", "{", "}");
        forEach((k, e) -> join.add(k + "=" + e));
        return join.toString();
    }
}

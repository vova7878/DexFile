package com.v7878.dex.ir.code;

import com.v7878.dex.ir.TypeKind;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * A value defined by a {@link PhiCollector}: one incoming {@code transition -> value} pair per
 * predecessor. The collector keeps no registry of its nodes, so a node hangs on its uses:
 * a node no use reaches is not part of the method.
 * <p>
 * Input edges must target this collector but may be detached while editing.
 * At verification the keys must match the collector's current predecessors.
 * <p>
 * Replacing incoming values can change the kind of the node.
 */
public final class PhiNode extends IRValue {
    private final PhiCollector collector;
    private final Map<Transition, IRValue> pairs = new LinkedHashMap<>(1);
    private final Map<Transition, IRValue> pairsView = Collections.unmodifiableMap(pairs);

    PhiNode(PhiCollector collector) {
        this.collector = collector;
    }

    /**
     * Creates a node with no incoming pairs for {@code collector}.
     */
    public static PhiNode of(PhiCollector collector) {
        return new PhiNode(collector);
    }

    @Override
    public PhiCollector source() {
        return collector;
    }

    /**
     * The common kind of the inputs reached through phi nodes and
     * {@link ThrowingIdentity} operands. Returns {@code V} if no kind is found,
     * the kinds disagree or a reached identity has no operand.
     */
    @Override
    public TypeKind kind() {
        return inferKind(this);
    }

    static TypeKind inferKind(IRValue root) {
        var seen = new LinkedHashSet<IRValue>();
        var work = new ArrayDeque<IRValue>();
        work.add(root);
        TypeKind kind = null;
        while (!work.isEmpty()) {
            var value = work.remove();
            if (!seen.add(value)) continue;
            if (value instanceof PhiNode phi) {
                work.addAll(phi.pairs.values());
            } else if (value instanceof ThrowingIdentity identity) {
                if (identity.value() == null) return TypeKind.V;
                work.add(identity.value());
            } else {
                var next = value.kind();
                if (kind != null && kind != next) return TypeKind.V;
                kind = next;
            }
        }
        return kind == null ? TypeKind.V : kind;
    }

    /**
     * An unmodifiable snapshot of distinct non-phi inputs, following only phi
     * pairs. A {@link ThrowingIdentity} contributes itself. Values appear in
     * breadth-first order, with pairs visited in insertion order.
     */
    public Set<IRValue> values() {
        return Collections.unmodifiableSet(resolved());
    }

    /**
     * Collects non-phi inputs in breadth-first order.
     */
    private LinkedHashSet<IRValue> resolved() {
        var resolved = new LinkedHashSet<IRValue>();
        var visited = new LinkedHashSet<>();
        var work = new ArrayDeque<PhiNode>();
        visited.add(this);
        work.add(this);
        while (!work.isEmpty()) {
            var node = work.poll();
            for (var value : node.pairs().values()) {
                if (value instanceof PhiNode phi) {
                    if (visited.add(phi)) {
                        work.add(phi);
                    }
                    continue;
                }
                resolved.add(value);
            }
        }
        return resolved;
    }

    public PhiCollector collector() {
        return collector;
    }

    /**
     * A live, read-only view of incoming pairs in insertion order.
     */
    public Map<Transition, IRValue> pairs() {
        return pairsView;
    }

    public IRValue get(Transition predecessor) {
        return pairs.get(predecessor);
    }

    /**
     * Records an input for an incoming edge. Repeating the same value instance
     * for that edge has no effect.
     *
     * @throws IllegalArgumentException if the edge does not enter the collector
     *                                  or already has a different value instance
     */
    public void add(Transition predecessor, IRValue value) {
        check(predecessor, value);
        var old = pairs.putIfAbsent(predecessor, value);
        if (old != null && old != value) {
            throw new IllegalArgumentException("The predecessor already has a value");
        }
    }

    /**
     * Records or replaces a pair.
     */
    public IRValue put(Transition predecessor, IRValue value) {
        check(predecessor, value);
        return pairs.put(predecessor, value);
    }

    public IRValue remove(Transition predecessor) {
        return pairs.remove(Objects.requireNonNull(predecessor));
    }

    private void check(Transition predecessor, IRValue value) {
        Objects.requireNonNull(predecessor);
        Objects.requireNonNull(value);
        if (predecessor.to() != collector) {
            throw new IllegalArgumentException("Edge targets a different collector");
        }
    }
}

package com.v7878.dex.ir.analysis;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.UseIndex;
import com.v7878.dex.ir.code.ArrayGet;
import com.v7878.dex.ir.code.ArrayLength;
import com.v7878.dex.ir.code.ArrayPut;
import com.v7878.dex.ir.code.FilledNewArray;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.InstanceGet;
import com.v7878.dex.ir.code.InstancePut;
import com.v7878.dex.ir.code.LocalPut;
import com.v7878.dex.ir.code.NewArray;
import com.v7878.dex.ir.code.NewInstance;

import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Snapshot of allocation origins and escape facts. A merge without a unique proven origin prevents
 * a no-escape guarantee for each input. The referenced graph objects remain mutable; discard this
 * analysis after operand, requirement, phi or control-flow edits.
 */
public final class AliasAnalysis {
    public enum Relation {MUST_ALIAS, NOT_ALIAS, MAY_ALIAS}

    public enum Escape {NO_ESCAPE, UNKNOWN}

    private final Map<IRValue, IRValue> origins;
    private final Map<IRValue, Escape> escapes;

    private AliasAnalysis(Map<IRValue, IRValue> origins, Map<IRValue, Escape> escapes) {
        this.origins = origins;
        this.escapes = escapes;
    }

    /**
     * Returns the unique proven allocation origin, or {@code value} when no origin is proven. A
     * foreign value therefore returns itself.
     */
    public IRValue origin(IRValue value) {
        return origins.getOrDefault(Objects.requireNonNull(value), value);
    }

    /**
     * Returns a proven relation between two values. Identical query objects must alias, distinct
     * proven allocations do not alias, and all other pairs may alias.
     */
    public Relation relation(IRValue a, IRValue b) {
        Objects.requireNonNull(a);
        Objects.requireNonNull(b);
        if (a == b) return Relation.MUST_ALIAS;
        var left = origins.get(a);
        var right = origins.get(b);
        if (left == null || right == null) return Relation.MAY_ALIAS;
        return left == right ? Relation.MUST_ALIAS : Relation.NOT_ALIAS;
    }

    /**
     * Returns whether a value is proven not to escape. Foreign values and values without a unique
     * proven allocation origin have unknown escape state.
     */
    public Escape escape(IRValue value) {
        Objects.requireNonNull(value);
        return escapes.getOrDefault(origin(value), Escape.UNKNOWN);
    }

    /**
     * Takes a snapshot of allocation origins and escape facts for {@code method}.
     */
    public static AliasAnalysis analyze(IRMethod method) {
        Objects.requireNonNull(method);
        var index = UseIndex.compute(method);
        var origins = new LinkedHashMap<IRValue, IRValue>();
        var escapes = new LinkedHashMap<IRValue, Escape>();
        var pending = new ArrayDeque<IRValue>();
        for (var value : index.values()) {
            if (value instanceof NewInstance || value instanceof NewArray || value instanceof FilledNewArray) {
                origins.put(value, value);
                escapes.put(value, Escape.NO_ESCAPE);
                pending.add(value);
            }
        }
        while (!pending.isEmpty()) {
            var value = pending.removeFirst();
            var origin = origins.get(value);
            for (var use : index.usesOf(value)) {
                if (use instanceof UseIndex.PhiInput input) {
                    var phi = input.user();
                    if (!origins.containsKey(phi) && phi.pairs().values().stream()
                            .allMatch(v -> origins.get(v) == origin)) {
                        origins.put(phi, origin);
                        pending.add(phi);
                    }
                }
            }
        }
        for (var entry : origins.entrySet()) {
            for (var use : index.usesOf(entry.getKey())) {
                boolean local = switch (use) {
                    case UseIndex.Requirement ignored -> true;
                    case UseIndex.PhiInput input -> origins.containsKey(input.user());
                    case UseIndex.Operand operand -> switch (operand.user()) {
                        case LocalPut ignored -> true;
                        case InstanceGet ignored -> true;
                        case InstancePut ignored ->
                                operand.slot().kind() == UseIndex.Slot.Kind.OBJECT;
                        case ArrayPut ignored -> operand.slot().kind() == UseIndex.Slot.Kind.ARRAY;
                        case ArrayGet ignored -> true;
                        case ArrayLength ignored -> true;
                        default -> false;
                    };
                };
                if (!local) {
                    escapes.put(entry.getValue(), Escape.UNKNOWN);
                    break;
                }
            }
        }
        return new AliasAnalysis(origins, escapes);
    }
}

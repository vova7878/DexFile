package com.v7878.dex.ir.analysis;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.UseIndex;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.PhiNode;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.BinaryOperator;
import java.util.function.Function;

final class IntegralFacts {
    private IntegralFacts() { /* no instances */ }

    static int width(TypeKind kind) {
        return switch (kind) {
            case I -> 32;
            case J -> 64;
            default ->
                    throw new IllegalArgumentException("Expected an integral value, got " + kind);
        };
    }

    static <T> Map<IRValue, T> compute(IRMethod method, Function<TypeKind, T> unknown,
                                       BinaryOperator<T> join,
                                       BiFunction<IRValue, Map<IRValue, T>, T> evaluate) {
        var index = UseIndex.compute(method);
        var facts = new LinkedHashMap<IRValue, T>();
        var pending = new LinkedHashSet<IRValue>();
        for (var value : index.values()) {
            var kind = value.kind();
            if (kind != TypeKind.I && kind != TypeKind.J) continue;
            facts.put(value, unknown.apply(kind));
            pending.add(value);
        }
        while (!pending.isEmpty()) {
            var value = pending.removeFirst();
            T next;
            if (value instanceof PhiNode phi) {
                next = null;
                for (var input : phi.pairs().values()) {
                    var fact = facts.get(input);
                    next = next == null ? fact : join.apply(next, fact);
                }
                if (next == null) continue;
            } else {
                next = evaluate.apply(value, facts);
            }
            if (next.equals(facts.get(value))) continue;
            facts.put(value, next);
            for (var use : index.usesOf(value)) {
                if (!(use instanceof UseIndex.Requirement) && facts.containsKey(use.user())) {
                    pending.add(use.user());
                }
            }
        }
        return facts;
    }
}

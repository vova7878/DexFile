package com.v7878.dex.ir.analysis;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.IRRewriter;
import com.v7878.dex.ir.code.IRInstruction;
import com.v7878.dex.ir.code.IRValue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.function.Function;

final class RedundantChecks {
    private RedundantChecks() {
    }

    static <K> void eliminate(IRMethod method, Function<IRInstruction, K> keyOf) {
        eliminate(method, keyOf, node -> node);
    }

    static <K> void eliminate(IRMethod method, Function<IRInstruction, K> keyOf,
                              Function<IRInstruction, IRValue> replacementOf) {
        var order = IRRewriter.reachableFrom(method.entry());
        var keys = new LinkedHashMap<IRInstruction, K>();
        var seen = new HashSet<K>();
        boolean repeated = false;
        for (var node : order) {
            var key = keyOf.apply(node);
            if (key == null) continue;
            keys.put(node, key);
            if (!seen.add(key)) repeated = true;
        }
        if (!repeated) return;

        var available = new HashMap<K, IRInstruction>();
        var replacements = new LinkedHashMap<IRValue, IRValue>();
        var dead = new ArrayList<IRInstruction>();
        Dominators.walk(order, (node, edge) -> {
            if (edge != null && edge.isNormal()) {
                var key = keys.get(edge.from());
                // Keep the outermost definition so replacements never form chains.
                if (key != null) available.putIfAbsent(key, edge.from());
            }
            var prior = available.get(keys.get(node));
            if (prior != null && node.requirements().isEmpty()) {
                replacements.put(node, replacementOf.apply(prior));
                dead.add(node);
            }
        }, edge -> {
            if (edge.isNormal()) available.remove(keys.get(edge.from()), edge.from());
        });
        if (dead.isEmpty()) return;
        IRRewriter.substitute(method, replacements);
        IRRewriter.removeDead(method, dead);
        clearDiscarded(method, order);
    }

    static void clearDiscarded(IRMethod method, List<IRInstruction> order) {
        var live = new LinkedHashSet<IRInstruction>();
        live.addAll(IRRewriter.reachableFrom(method.entry()));
        for (var node : order) {
            if (!live.contains(node)) IRRewriter.clearSuccessors(node);
        }
    }
}

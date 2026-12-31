package com.v7878.dex.ir.util;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.code.IRInstruction;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.PhiCollector;
import com.v7878.dex.ir.code.PhiNode;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The phi nodes a method's uses reach: the operands and survival requirements
 * of the instructions reachable from the method entry node, closed over the
 * pairs of every phi already reached, grouped per collector in
 * first-discovery order. A phi no use reaches is not part of the method.
 */
public final class ReachablePhis {
    private ReachablePhis() {
    }

    /**
     * Groups the reached phi nodes by their collector.
     */
    public static Map<PhiCollector, List<PhiNode>> of(IRMethod method) {
        var reached = new LinkedHashSet<PhiNode>();
        var grouped = new LinkedHashMap<PhiCollector, List<PhiNode>>();
        var seen = new LinkedHashSet<IRInstruction>();
        var work = new ArrayDeque<IRInstruction>();
        var entry = method.entry();
        seen.add(entry);
        work.add(entry);
        while (!work.isEmpty()) {
            var instruction = work.poll();
            gather(instruction.operands(), reached, grouped);
            gather(instruction.requirements(), reached, grouped);
            for (var edge : instruction.successors()) {
                if (seen.add(edge.to())) {
                    work.add(edge.to());
                }
            }
        }
        return grouped;
    }

    private static void gather(List<IRValue> values, Set<PhiNode> reached,
                               Map<PhiCollector, List<PhiNode>> grouped) {
        for (var value : values) {
            if (!(value instanceof PhiNode root) || reached.contains(root)) {
                continue;
            }
            var pending = new ArrayDeque<PhiNode>();
            pending.push(root);
            while (!pending.isEmpty()) {
                var phi = pending.pop();
                if (!reached.add(phi)) {
                    continue;
                }
                grouped.computeIfAbsent(phi.collector(), ignored -> new ArrayList<>()).add(phi);
                for (var input : new ArrayList<>(phi.pairs().values()).reversed()) {
                    if (input instanceof PhiNode next) {
                        pending.push(next);
                    }
                }
            }
        }
    }
}

package com.v7878.dex.ir.analysis;

import com.v7878.dex.ir.code.IRInstruction;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.Parameter;
import com.v7878.dex.ir.code.PlainThrowingInstruction;
import com.v7878.dex.ir.code.Transition;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Snapshot of dominance and SSA availability in a reachable control-flow graph, including
 * exceptional transitions. The referenced graph objects remain mutable; discard this analysis
 * after operand, requirement, phi or control-flow edits.
 */
public final class Dominators {
    private final Map<IRInstruction, Integer> indexOf;
    private final int[] preorder;
    private final int[] postorder;

    private final Map<IRInstruction, List<Transition>> predecessors;
    private final Transition[] normalEdges;
    private final Transition[] entering;

    private Dominators(Map<IRInstruction, Integer> indexOf,
                       int[] preorder, int[] postorder) {
        this.indexOf = indexOf;
        this.preorder = preorder;
        this.postorder = postorder;
        predecessors = new LinkedHashMap<>(preorder.length);
        normalEdges = new Transition[preorder.length];
        entering = new Transition[preorder.length];
    }

    /**
     * Computes the dominator tree of the reachable subgraph.
     */
    public static Dominators compute(IRInstruction entry, Set<IRInstruction> reachable) {
        Objects.requireNonNull(entry);
        Objects.requireNonNull(reachable);
        int capacity = reachable.size() + 1;
        var indexOf = new LinkedHashMap<IRInstruction, Integer>(capacity);
        var order = new IRInstruction[capacity];
        var cursor = new int[capacity];
        // Active frames grow from the left; finished nodes form reverse postorder on the right.
        int depth = 0;
        int base = capacity;
        order[0] = entry;
        indexOf.put(entry, -1);
        while (depth >= 0) {
            var node = order[depth];
            var edges = node.successors();
            if (cursor[depth] == edges.size()) {
                order[--base] = node;
                depth--;
            } else {
                var target = edges.get(cursor[depth]++).to();
                if (reachable.contains(target) && indexOf.putIfAbsent(target, -1) == null) {
                    order[++depth] = target;
                    cursor[depth] = 0;
                }
            }
        }
        int count = capacity - base;
        for (int i = 0; i < count; i++) indexOf.put(order[base + i], i);
        var idom = new int[count];
        Arrays.fill(idom, -1);
        idom[0] = 0;
        boolean changed = true;
        while (changed) {
            changed = false;
            for (int i = 1; i < count; i++) {
                var node = order[base + i];
                int candidate = -1;
                for (var transition : node.predecessors()) {
                    var from = transition.from();
                    Integer fromIndex = indexOf.get(from);
                    if (fromIndex == null || idom[fromIndex] < 0) {
                        continue;
                    }
                    if (candidate < 0) {
                        candidate = fromIndex;
                    } else {
                        candidate = intersect(idom, candidate,
                                fromIndex);
                    }
                }
                if (candidate >= 0 && idom[i] != candidate) {
                    idom[i] = candidate;
                    changed = true;
                }
            }
        }

        // Consume first-child links and return through the immediate dominator.
        int[] child = cursor;
        Arrays.fill(child, -1);
        var sibling = new int[count];
        for (int i = count - 1; i > 0; i--) {
            sibling[i] = child[idom[i]];
            child[idom[i]] = i;
        }
        var preorder = new int[count];
        var postorder = new int[count];
        int clock = 0;
        int node = 0;
        preorder[node] = clock++;
        while (true) {
            int next = child[node];
            if (next >= 0) {
                child[node] = sibling[next];
                node = next;
                preorder[node] = clock++;
            } else {
                postorder[node] = clock++;
                if (node == 0) break;
                node = idom[node];
            }
        }
        var result = new Dominators(indexOf, preorder, postorder);
        for (int i = 0; i < count; i++) {
            var current = order[base + i];
            result.predecessors.put(current, List.copyOf(current.predecessors()));
            if (current instanceof PlainThrowingInstruction throwing) {
                result.normalEdges[i] = throwing.next();
            }
        }
        // Only edges from outside the target's dominator subtree can enter it
        // for the first time. Parallel transitions are separate ways in.
        for (int i = 1; i < count; i++) {
            var target = order[base + i];
            for (var edge : result.predecessors.get(target)) {
                if (!indexOf.containsKey(edge.from()) || result.dominates(target, edge.from()))
                    continue;
                if (result.entering[i] != null) {
                    result.entering[i] = null;
                    break;
                }
                result.entering[i] = edge;
            }
        }
        return result;
    }

    /**
     * Whether every path to the node visits the given instruction, including
     * paths on which it throws. A reachable instruction dominates itself.
     */
    public boolean dominates(IRInstruction dominator, IRInstruction node) {
        Objects.requireNonNull(dominator);
        Objects.requireNonNull(node);
        Integer dominatorIndex = indexOf.get(dominator);
        Integer nodeIndex = indexOf.get(node);
        if (dominatorIndex == null || nodeIndex == null) {
            return false;
        }
        return preorder[dominatorIndex] <= preorder[nodeIndex]
                && postorder[nodeIndex] <= postorder[dominatorIndex];
    }

    /**
     * Whether every path from the entry to the node traverses the given edge.
     */
    public boolean dominates(Transition edge, IRInstruction node) {
        Objects.requireNonNull(edge);
        Objects.requireNonNull(node);
        Integer target = indexOf.get(edge.to());
        return target != null && edge.equals(entering[target]) && dominates(edge.to(), node);
    }

    /**
     * Whether the value is available as an operand or requirement at the node.
     * A throwing instruction produces its result only on normal completion.
     * Phi values are available at their collector.
     */
    public boolean isAvailable(IRValue value, IRInstruction node) {
        Objects.requireNonNull(value);
        Objects.requireNonNull(node);
        if (!indexOf.containsKey(node)) return false;
        if (value instanceof Parameter parameter) {
            var parameters = node.owner().parameters();
            return parameter.index() < parameters.size()
                    && parameter.equals(parameters.get(parameter.index()));
        }
        var definition = value.source();
        if (definition == null) return true;
        if (definition == node && value == definition) return false;
        if (definition instanceof PlainThrowingInstruction throwing && throwing.canThrow()) {
            Integer definitionIndex = indexOf.get(definition);
            var normal = definitionIndex == null ? null : normalEdges[definitionIndex];
            return normal != null && dominates(normal, node);
        }
        return dominates(definition, node);
    }

    /**
     * Whether the value is available as a phi input on the given transition.
     * The source instruction's own result is available on normal edges only.
     */
    public boolean isAvailable(IRValue value, Transition edge) {
        Objects.requireNonNull(value);
        Objects.requireNonNull(edge);
        var incoming = predecessors.get(edge.to());
        if (incoming == null || !incoming.contains(edge)) return false;
        if (value == edge.from()) return edge.isNormal() && indexOf.containsKey(edge.from());
        return isAvailable(value, edge.from());
    }

    // The snapshot starts at the entry and contains exactly the reachable nodes.
    // A unique entering edge dominates this entire subtree, including its root.
    static void walk(List<IRInstruction> order, BiConsumer<IRInstruction, Transition> enter,
                     Consumer<Transition> leave) {
        var reachable = new LinkedHashSet<IRInstruction>();
        reachable.addAll(order);
        var dom = compute(order.getFirst(), reachable);
        var entries = new IRInstruction[2 * order.size()];
        var exits = new IRInstruction[2 * order.size()];
        for (var node : order) {
            int index = dom.indexOf.get(node);
            entries[dom.preorder[index]] = node;
            if (dom.entering[index] != null) exits[dom.postorder[index]] = node;
        }
        for (int i = 0; i < entries.length; i++) {
            var node = entries[i];
            if (node != null) {
                int index = dom.indexOf.get(node);
                enter.accept(node, dom.entering[index]);
            }
            node = exits[i];
            if (node != null) {
                int index = dom.indexOf.get(node);
                leave.accept(dom.entering[index]);
            }
        }
    }

    private static int intersect(int[] idom, int a, int b) {
        while (a != b) {
            while (a > b) {
                a = idom[a];
            }
            while (b > a) {
                b = idom[b];
            }
        }
        return a;
    }
}

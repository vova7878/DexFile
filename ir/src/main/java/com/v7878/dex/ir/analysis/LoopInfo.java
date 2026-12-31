package com.v7878.dex.ir.analysis;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.IRRewriter;
import com.v7878.dex.ir.code.IRInstruction;
import com.v7878.dex.ir.code.Transition;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Natural loops identified by back edges whose targets dominate their sources.
 */
public final class LoopInfo {
    public static final class Loop {
        private final IRInstruction header;
        private final List<Transition> backEdges;
        private final Set<IRInstruction> nodes;
        private final Set<IRInstruction> nodeView;
        private Loop parent;

        Loop(IRInstruction header, List<Transition> backEdges, Set<IRInstruction> nodes) {
            this.header = header;
            this.backEdges = List.copyOf(backEdges);
            this.nodes = nodes;
            this.nodeView = Collections.unmodifiableSet(nodes);
        }

        public IRInstruction header() {
            return header;
        }

        public List<Transition> backEdges() {
            return backEdges;
        }

        public Set<IRInstruction> nodes() {
            return nodeView;
        }

        public Loop parent() {
            return parent;
        }

        public int depth() {
            int depth = 1;
            for (var loop = parent; loop != null; loop = loop.parent) depth++;
            return depth;
        }

        public boolean contains(IRInstruction node) {
            return nodes.contains(node);
        }

        public boolean contains(Loop other) {
            for (var loop = other; loop != null; loop = loop.parent) if (loop == this) return true;
            return false;
        }
    }

    private final List<Loop> loops;
    private final Map<IRInstruction, Loop> innermost;

    private LoopInfo(List<Loop> loops, Map<IRInstruction, Loop> innermost) {
        this.loops = List.copyOf(loops);
        this.innermost = innermost;
    }

    public static LoopInfo compute(IRMethod method) {
        Objects.requireNonNull(method);
        var order = IRRewriter.reachableFrom(method.entry());
        var reachable = new LinkedHashSet<IRInstruction>();
        reachable.addAll(order);
        var dominators = Dominators.compute(method.entry(), reachable);
        var byHeader = new LinkedHashMap<IRInstruction, List<Transition>>();
        for (var node : order) {
            for (var edge : node.successors()) {
                if (reachable.contains(edge.to()) && dominators.dominates(edge.to(), node)) {
                    byHeader.computeIfAbsent(edge.to(), ignored -> new ArrayList<>()).add(edge);
                }
            }
        }
        var loops = new ArrayList<Loop>();
        for (var node : order) {
            var backedges = byHeader.get(node);
            if (backedges == null) continue;
            var nodes = new LinkedHashSet<IRInstruction>();
            var work = new ArrayDeque<IRInstruction>();
            nodes.add(node);
            for (var edge : backedges) {
                if (nodes.add(edge.from())) work.add(edge.from());
            }
            while (!work.isEmpty()) {
                var current = work.removeFirst();
                for (var edge : current.predecessors()) {
                    if (edge.from() == node) continue;
                    if (reachable.contains(edge.from()) && nodes.add(edge.from()))
                        work.add(edge.from());
                }
            }
            loops.add(new Loop(node, backedges, nodes));
        }
        // Smaller natural loops are nested first. Equal-node loops share one region;
        // retain the first deterministic header as parent of no additional loop.
        loops.sort(Comparator.comparingInt((Loop loop) -> loop.nodes.size()));
        for (int i = 0; i < loops.size(); i++) {
            var inner = loops.get(i);
            for (int j = i + 1; j < loops.size(); j++) {
                var outer = loops.get(j);
                if (outer.nodes.containsAll(inner.nodes)) {
                    inner.parent = outer;
                    break;
                }
            }
        }
        var positions = new LinkedHashMap<IRInstruction, Integer>();
        for (int i = 0; i < order.size(); i++) positions.put(order.get(i), i);
        loops.sort(Comparator.comparingInt(loop -> positions.get(loop.header)));
        var innermost = new LinkedHashMap<IRInstruction, Loop>();
        for (var node : order) {
            for (var loop : loops) {
                if (!loop.nodes.contains(node)) continue;
                var prior = innermost.get(node);
                if (prior == null || loop.nodes.size() < prior.nodes.size())
                    innermost.put(node, loop);
            }
        }
        return new LoopInfo(loops, innermost);
    }

    public List<Loop> loops() {
        return loops;
    }

    public Loop loopFor(IRInstruction node) {
        return innermost.get(node);
    }

    public boolean isLoopHeader(IRInstruction node) {
        var loop = innermost.get(node);
        return loop != null && loop.header == node;
    }
}

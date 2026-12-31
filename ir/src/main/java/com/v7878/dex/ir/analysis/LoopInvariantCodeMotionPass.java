package com.v7878.dex.ir.analysis;

import com.v7878.dex.ir.IRCloner;
import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.IRRewriter;
import com.v7878.dex.ir.code.IRInstruction;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.PhiNode;
import com.v7878.dex.ir.code.ReturnValue;
import com.v7878.dex.ir.code.ReturnVoid;
import com.v7878.dex.ir.code.iface.PlainExecution;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.Objects;

/**
 * Hoists nonthrowing, side-effect-free computations into guaranteed loop preheaders.
 */
public final class LoopInvariantCodeMotionPass implements IRPass {
    public static final LoopInvariantCodeMotionPass INSTANCE = new LoopInvariantCodeMotionPass();

    private LoopInvariantCodeMotionPass() {
    }

    @Override
    public void pass(IRMethod method) {
        Objects.requireNonNull(method);
        var info = LoopInfo.compute(method);
        // Deepest loops first: a computation hoisted from an inner loop can
        // become invariant in its parent and move again in the same pass.
        var loops = new ArrayList<>(info.loops());
        loops.sort((a, b) -> Integer.compare(b.depth(), a.depth()));
        for (var loop : loops) hoist(method, loop);
    }

    private static void hoist(IRMethod method, LoopInfo.Loop loop) {
        var preheader = preheader(loop);
        if (preheader == null) return;
        var order = IRRewriter.reachableFrom(method.entry());
        var required = new LinkedHashSet<IRValue>();
        for (var node : order) required.addAll(node.requirements());
        var movable = new ArrayList<IRInstruction>();
        for (var node : order) {
            if (!loop.contains(node) || node == loop.header() || !Purity.isPure(node)
                    || required.contains(node) || !node.requirements().isEmpty()) continue;
            boolean invariant = true;
            for (var operand : node.operands()) {
                if (operand instanceof PhiNode || operand.source() != null && loop.contains(operand.source())) {
                    invariant = false;
                    break;
                }
            }
            if (invariant) movable.add(node);
        }
        // Definitions inside the loop can become movable after their inputs move.
        boolean changed = true;
        while (changed) {
            changed = false;
            for (var node : order) {
                if (movable.contains(node) || !loop.contains(node) || node == loop.header()
                        || !Purity.isPure(node) || required.contains(node)
                        || !node.requirements().isEmpty()) continue;
                boolean invariant = true;
                for (var operand : node.operands()) {
                    if (operand instanceof PhiNode) {
                        invariant = false;
                        break;
                    }
                    var source = operand.source();
                    if (source != null && loop.contains(source) && !movable.contains(source)) {
                        invariant = false;
                        break;
                    }
                }
                if (invariant) {
                    movable.add(node);
                    changed = true;
                }
            }
        }
        if (movable.isEmpty()) return;
        var incomingEdge = preheader.next();
        var cloner = new IRCloner(method);
        var replacements = new IdentityHashMap<IRValue, IRValue>();
        var dead = new ArrayList<IRInstruction>();
        for (var original : movable) {
            if (required.contains(original)) continue;
            var copy = cloner.copy(original);
            if (!(copy instanceof PlainExecution plainCopy))
                throw new IllegalStateException("Plain pure computation expected");
            plainCopy.setNext(loop.header());
            preheader.setNext(copy);
            preheader = plainCopy;
            replacements.put(original, copy);
            dead.add(original);
        }
        if (dead.isEmpty()) return;
        IRRewriter.rekeyPhiPairs(incomingEdge, preheader.next());
        IRRewriter.substitute(method, replacements);
        IRRewriter.removeDead(method, dead);
        RedundantChecks.clearDiscarded(method, order);
    }

    private static PlainExecution preheader(LoopInfo.Loop loop) {
        IRInstruction candidate = null;
        for (var edge : loop.header().predecessors()) {
            if (loop.backEdges().contains(edge)) continue;
            if (candidate != null && candidate != edge.from()) return null;
            candidate = edge.from();
        }
        if (!(candidate instanceof PlainExecution plain) || candidate instanceof ReturnValue
                || candidate instanceof ReturnVoid) return null;
        if (plain.next() == null || plain.next().to() != loop.header()) return null;
        return plain;
    }
}

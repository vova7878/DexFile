package com.v7878.dex.ir.analysis;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.IRRewriter;
import com.v7878.dex.ir.code.IRInstruction;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.PhiNode;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashSet;

/**
 * Removes pure computations that do not contribute to effects, control flow,
 * debug writes or survival requirements. Preserves nonterminating loops.
 */
public final class DeadCodeEliminationPass implements IRPass {
    public static final DeadCodeEliminationPass INSTANCE = new DeadCodeEliminationPass();

    private DeadCodeEliminationPass() {
    }

    @Override
    public void pass(IRMethod method) {
        var order = IRRewriter.reachableFrom(method.entry());
        var live = new LinkedHashSet<IRValue>();
        var work = new ArrayDeque<IRValue>();
        for (var node : order) {
            if (!node.requirements().isEmpty() || !Purity.isPure(node)) {
                work.add(node);
            }
        }
        while (!work.isEmpty()) {
            var value = work.remove();
            if (!live.add(value)) continue;
            if (value instanceof IRInstruction node) {
                work.addAll(node.operands());
                work.addAll(node.requirements());
            } else if (value instanceof PhiNode phi) {
                work.addAll(phi.pairs().values());
            }
        }
        var dead = new ArrayList<IRInstruction>();
        boolean removesHandlers = false;
        for (var node : order) {
            if (!live.contains(node)) {
                dead.add(node);
                removesHandlers |= node.successors().size() > 1;
            }
        }
        IRRewriter.removeDead(method, dead);
        if (removesHandlers) {
            var remaining = new LinkedHashSet<IRInstruction>();
            remaining.addAll(IRRewriter.reachableFrom(method.entry()));
            for (var node : order) {
                if (!remaining.contains(node)) IRRewriter.clearSuccessors(node);
            }
        }
    }
}

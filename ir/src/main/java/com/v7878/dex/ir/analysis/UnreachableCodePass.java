package com.v7878.dex.ir.analysis;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.IRRewriter;
import com.v7878.dex.ir.code.IRInstruction;

import java.util.LinkedHashSet;
import java.util.Objects;

/**
 * Restores the reachability consistency of the instruction graph after
 * transformations leave unreachable instructions whose edges still point into
 * the reachable code.
 * <p>
 * The model keeps no global instruction list, so an unreachable instruction is
 * not an object that can be collected here; it is discovered through the
 * predecessors of the reachable instructions. An instruction whose outgoing
 * edge reaches a reachable instruction is a predecessor outside the graph of
 * {@link VerifyPass}; the pass, without deleting any instruction, clears every
 * successor edge of each such instruction with
 * {@link IRRewriter#clearSuccessors(IRInstruction)}. Clearing also drops the phi pairs keyed
 * by edges that entered reachable phi collectors.
 * <p>
 * Reachable instructions and their edges are left unchanged. Unreachable
 * instructions keep their place with no outgoing edges, ready for any
 * unreachable-code cleanup; a graph that was already consistent is left
 * identical. The pass is deterministic and idempotent.
 */
public final class UnreachableCodePass implements IRPass {
    public static final UnreachableCodePass INSTANCE = new UnreachableCodePass();

    private UnreachableCodePass() {
    }

    /**
     * Runs the pass over the method.
     */
    @Override
    public void pass(IRMethod method) {
        Objects.requireNonNull(method);
        var reachableList = IRRewriter.reachableFrom(method.entry());
        var reachable = new LinkedHashSet<IRInstruction>();
        reachable.addAll(reachableList);
        var dangling = new LinkedHashSet<IRInstruction>();
        for (var instruction : reachableList) {
            for (var transition : instruction.predecessors()) {
                var from = transition.from();
                if (!reachable.contains(from)) {
                    dangling.add(from);
                }
            }
        }
        for (var source : dangling) {
            IRRewriter.clearSuccessors(source);
        }
    }
}

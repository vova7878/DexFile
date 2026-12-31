package com.v7878.dex.ir.analysis;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.code.BinaryOperator;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.IntConstant;
import com.v7878.dex.ir.code.LongConstant;
import com.v7878.dex.ir.code.PhiCollector;
import com.v7878.dex.ir.code.PhiNode;
import com.v7878.dex.ir.code.Transition;
import com.v7878.dex.ir.code.enums.BinOp;
import com.v7878.dex.ir.util.ReachablePhis;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Snapshot of affine phis in natural loops with exactly one back edge and a constant additive or
 * subtractive update. The referenced graph objects remain mutable; discard this analysis after
 * operand, requirement, phi or control-flow edits.
 */
public final class InductionVariableAnalysis {
    /**
     * A recognized affine induction. This analysis does not prove overflow freedom, so
     * {@code mayWrap} is always true.
     */
    public record Induction(PhiNode phi, IRValue initial, long step,
                            List<Transition> backEdges, boolean mayWrap) {
        public Induction {
            backEdges = List.copyOf(backEdges);
        }
    }

    private final Map<PhiNode, Induction> values;
    private final List<Induction> ordered;

    private InductionVariableAnalysis(Map<PhiNode, Induction> values, List<Induction> ordered) {
        this.values = values;
        this.ordered = List.copyOf(ordered);
    }

    /**
     * Returns the recognized induction for {@code phi}, or null for an unrecognized or foreign phi.
     */
    public Induction get(PhiNode phi) {
        return values.get(Objects.requireNonNull(phi));
    }

    /**
     * Returns an unmodifiable snapshot in deterministic discovery order.
     */
    public List<Induction> values() {
        return ordered;
    }

    /**
     * Recognizes induction variables in {@code method}. The loop information must have been
     * computed for the same unchanged method graph.
     */
    public static InductionVariableAnalysis analyze(IRMethod method, LoopInfo loops) {
        Objects.requireNonNull(method);
        Objects.requireNonNull(loops);
        var result = new LinkedHashMap<PhiNode, Induction>();
        var ordered = new ArrayList<Induction>();
        for (var loop : loops.loops()) {
            if (!(loop.header() instanceof PhiCollector collector)) continue;
            for (var phi : ReachablePhis.of(method).getOrDefault(collector, List.of())) {
                if (loop.backEdges().size() != 1 || phi.pairs().size() != 2) continue;
                var back = loop.backEdges().getFirst();
                var initialEdge = phi.pairs().keySet().stream().filter(edge -> edge != back).findFirst().orElse(null);
                if (initialEdge == null) continue;
                var update = phi.get(back);
                if (!(update instanceof BinaryOperator bin) || bin.kind() != phi.kind()) continue;
                Long step = null;
                if (bin.left() == phi && bin.op() == BinOp.ADD) step = constant(bin.right());
                else if (bin.right() == phi && bin.op() == BinOp.ADD) step = constant(bin.left());
                else if (bin.left() == phi && bin.op() == BinOp.SUB) {
                    var value = constant(bin.right());
                    if (value != null) step = -value;
                }
                if (step == null) continue;
                var induction = new Induction(phi, phi.get(initialEdge), step, loop.backEdges(), true);
                result.put(phi, induction);
                ordered.add(induction);
            }
        }
        return new InductionVariableAnalysis(result, ordered);
    }

    private static Long constant(IRValue value) {
        if (value instanceof IntConstant constant) return (long) constant.value();
        if (value instanceof LongConstant constant) return constant.value();
        return null;
    }
}

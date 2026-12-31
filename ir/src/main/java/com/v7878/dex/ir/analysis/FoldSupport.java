package com.v7878.dex.ir.analysis;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.IRRewriter;
import com.v7878.dex.ir.code.IRInstruction;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.iface.OneOperand;
import com.v7878.dex.ir.code.iface.TwoOperand;

import java.util.IdentityHashMap;
import java.util.Objects;

/**
 * The shared value-simplification driver: substitutes the replacement value of
 * every evaluated used instruction to a fixpoint.
 */
final class FoldSupport {

    private FoldSupport() {
    }

    interface Evaluator {
        /**
         * Returns the replacement value for the instruction, or {@code null}
         * when the instruction stays as it is. A replacement equal to the
         * instruction itself is ignored.
         */
        IRValue evaluate(IRInstruction instruction);
    }

    // A direct SSA operand dominates its user, so breadth-first order visits
    // its definition first. Phi inputs are uses, not evaluation dependencies.
    static void fold(IRMethod method, Evaluator evaluator) {
        Objects.requireNonNull(method);
        Objects.requireNonNull(evaluator);
        var used = IRRewriter.usedValues(method);
        var substitution = new IdentityHashMap<IRValue, IRValue>();
        for (var instruction : IRRewriter.reachable(method)) {
            if (!(instruction instanceof OneOperand unary) || !used.contains(instruction)) continue;
            var first = substitution.get(unary.operand1());
            if (first != null) unary.setOperand1(first);
            if (unary instanceof TwoOperand binary) {
                var second = substitution.get(binary.operand2());
                if (second != null) binary.setOperand2(second);
            }
            var replacement = evaluator.evaluate(instruction);
            if (replacement != null && replacement != instruction) {
                substitution.put(instruction, replacement);
            }
        }
        IRRewriter.substitute(method, substitution);
    }
}

package com.v7878.dex.ir.analysis;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.IRRewriter;
import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.code.BinaryOperator;
import com.v7878.dex.ir.code.BranchIf;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.InstanceOf;
import com.v7878.dex.ir.code.IntConstant;
import com.v7878.dex.ir.code.Nop;
import com.v7878.dex.ir.code.PhiCollector;
import com.v7878.dex.ir.code.enums.BinOp;
import com.v7878.dex.ir.code.enums.Condition;
import com.v7878.dex.ir.util.ReachablePhis;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;

/**
 * Turns a direct two-way zero/one phi diamond into a normalized condition or its complement.
 */

public final class SelectSimplifyPass implements IRPass {
    public static final SelectSimplifyPass INSTANCE = new SelectSimplifyPass();

    private SelectSimplifyPass() {
    }

    @Override
    public void pass(IRMethod method) {
        Objects.requireNonNull(method);
        var phis = ReachablePhis.of(method);
        for (var node : IRRewriter.reachableFrom(method.entry())) {
            if (!(node instanceof BranchIf branch) || branch.condition() == null
                    || branch.condition().isObject() || branch.trueBranch() == null
                    || branch.falseBranch() == null || branch.trueTarget() != branch.falseTarget()
                    || !(branch.trueTarget() instanceof PhiCollector collector)
                    || !branch.requirements().isEmpty() || !collector.requirements().isEmpty())
                continue;
            var values = phis.getOrDefault(collector, List.of());
            if (values.size() != 1) continue;
            var phi = values.getFirst();
            if (phi.pairs().size() != 2) continue;
            var trueValue = constant(phi.get(branch.trueBranch()));
            var falseValue = constant(phi.get(branch.falseBranch()));
            if (trueValue == null || falseValue == null || !normalized(branch)) continue;
            IRValue replacement;
            boolean nonZero = switch (branch.condition()) {
                case NE_INT -> true;
                case EQ_INT -> false;
                default -> throw new AssertionError();
            };
            if (trueValue == 1 && falseValue == 0)
                replacement = nonZero ? branch.left() : complement(branch.left(), method);
            else if (trueValue == 0 && falseValue == 1)
                replacement = nonZero ? complement(branch.left(), method) : branch.left();
            else continue;
            var substitutions = new IdentityHashMap<IRValue, IRValue>();
            substitutions.put(phi, replacement);
            IRRewriter.substitute(method, substitutions);
            var replacementNode = replacement instanceof BinaryOperator op ? op : Nop.of(method);
            var selected = branch.trueBranch();
            IRRewriter.replaceBranchWithJump(branch, replacementNode, selected);
            if (phi.pairs().isEmpty()) IRRewriter.bypass(collector);
        }
    }

    private static boolean normalized(BranchIf branch) {
        return branch.left() instanceof InstanceOf
                && branch.right() instanceof IntConstant right && right.value() == 0
                && (branch.condition() == Condition.EQ_INT
                || branch.condition() == Condition.NE_INT);
    }

    private static BinaryOperator complement(IRValue value, IRMethod method) {
        return BinaryOperator.of(method, BinOp.XOR, TypeKind.I, value, IntConstant.of(1));
    }

    private static Integer constant(IRValue value) {
        return value instanceof IntConstant constant && (constant.value() == 0 || constant.value() == 1)
                ? constant.value() : null;
    }
}

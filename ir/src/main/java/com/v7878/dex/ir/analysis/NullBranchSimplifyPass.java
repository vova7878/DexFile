package com.v7878.dex.ir.analysis;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.IRRewriter;
import com.v7878.dex.ir.code.BranchIf;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.InstanceOf;
import com.v7878.dex.ir.code.IntConstant;
import com.v7878.dex.ir.code.NullConstant;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;

/**
 * Folds reference null tests and zero-valued instance-of tests proven by edge facts.
 */
public final class NullBranchSimplifyPass implements IRPass {
    public static final NullBranchSimplifyPass INSTANCE = new NullBranchSimplifyPass();

    private NullBranchSimplifyPass() {
    }

    @Override
    public void pass(IRMethod method) {
        var order = IRRewriter.reachable(method);
        var required = new LinkedHashSet<IRValue>();
        for (var node : order) required.addAll(node.requirements());
        var decisions = new LinkedHashMap<BranchIf, Boolean>();
        var candidates = new LinkedHashSet<IRValue>();
        for (var node : order) {
            if (!(node instanceof BranchIf branch) || required.contains(branch)) continue;
            if (branch.condition().isObject()) {
                if (branch.left() instanceof NullConstant) candidates.add(branch.right());
                if (branch.right() instanceof NullConstant) candidates.add(branch.left());
            } else {
                InstanceOf test = null;
                if (branch.left() instanceof InstanceOf left && branch.right() instanceof IntConstant c
                        && c.value() == 0) test = left;
                if (branch.right() instanceof InstanceOf right && branch.left() instanceof IntConstant c
                        && c.value() == 0) test = right;
                if (test != null) candidates.add(test.value());
            }
        }
        if (candidates.isEmpty()) return;
        var facts = NullFactAnalysis.analyze(method, candidates);
        for (var node : order) {
            if (!(node instanceof BranchIf branch) || required.contains(branch)) continue;
            var decision = decide(branch, facts);
            if (decision != null) decisions.put(branch, decision);
        }
        if (!decisions.isEmpty()) IRRewriter.replaceBranches(method, decisions);
    }

    private static Boolean decide(BranchIf branch, NullFactAnalysis.Facts facts) {
        if (branch.condition().isObject()) {
            IRValue value;
            if (branch.left() instanceof NullConstant
                    && !(branch.right() instanceof NullConstant)) {
                value = branch.right();
            } else if (branch.right() instanceof NullConstant
                    && !(branch.left() instanceof NullConstant)) {
                value = branch.left();
            } else {
                return null;
            }
            var nullability = facts.before(branch, value);
            if (nullability == NullFactAnalysis.Nullability.UNKNOWN
                    || nullability == NullFactAnalysis.Nullability.BOTTOM) return null;
            boolean equal = nullability == NullFactAnalysis.Nullability.NULL;
            return switch (branch.condition()) {
                case EQ_OBJ -> equal;
                case NE_OBJ -> !equal;
                default -> null;
            };
        }
        InstanceOf test = null;
        if (branch.left() instanceof InstanceOf left && branch.right() instanceof IntConstant right
                && right.value() == 0) test = left;
        if (branch.right() instanceof InstanceOf right && branch.left() instanceof IntConstant left
                && left.value() == 0) test = right;
        if (test != null && facts.before(branch, test.value()) == NullFactAnalysis.Nullability.NULL) {
            return switch (branch.condition()) {
                case EQ_INT -> true;
                case NE_INT -> false;
                default -> null;
            };
        }
        return null;
    }
}

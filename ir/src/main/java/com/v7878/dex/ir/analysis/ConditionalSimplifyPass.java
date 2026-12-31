package com.v7878.dex.ir.analysis;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.IRRewriter;
import com.v7878.dex.ir.code.BranchIf;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.Transition;
import com.v7878.dex.ir.code.enums.Condition;

import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;

/**
 * Uses a dominating comparison to fold equivalent or reversed comparisons on its edges.
 */
public final class ConditionalSimplifyPass implements IRPass {
    public static final ConditionalSimplifyPass INSTANCE = new ConditionalSimplifyPass();

    private ConditionalSimplifyPass() {
    }

    private record ComparisonKey(IRValue left, IRValue right, Condition condition) {
        @Override
        public boolean equals(Object obj) {
            return this == obj || obj instanceof ComparisonKey(
                    IRValue otherLeft, IRValue otherRight, Condition otherCondition
            ) && left == otherLeft && right == otherRight && condition == otherCondition;
        }

        @Override
        public int hashCode() {
            int result = System.identityHashCode(left);
            result = 31 * result + System.identityHashCode(right);
            return 31 * result + condition.ordinal();
        }
    }

    private record ActiveComparison(BranchIf branch, boolean outcome) {
    }

    @Override
    public void pass(IRMethod method) {
        Objects.requireNonNull(method);
        var order = IRRewriter.reachableFrom(method.entry());
        var required = new LinkedHashSet<IRValue>();
        for (var node : order) required.addAll(node.requirements());
        var decisions = new LinkedHashMap<BranchIf, Boolean>();
        Map<ComparisonKey, ArrayDeque<ActiveComparison>> active = new LinkedHashMap<>();
        Dominators.walk(order, (node, edge) -> {
            activate(active, edge);
            if (!(node instanceof BranchIf branch) || required.contains(branch)
                    || !branch.requirements().isEmpty()) return;
            var comparisons = active.get(new ComparisonKey(
                    branch.left(), branch.right(), branch.condition()));
            if (comparisons == null) return;
            for (var comparison : comparisons) {
                var outer = comparison.branch();
                if (outer == branch) continue;
                var sameCondition = sameCondition(outer, branch);
                if (sameCondition != null) {
                    decisions.put(branch, sameCondition == comparison.outcome());
                }
                break;
            }
        }, edge -> deactivate(active, edge));
        IRRewriter.replaceBranches(method, decisions);
        RedundantChecks.clearDiscarded(method, order);
    }

    private static void activate(Map<ComparisonKey, ArrayDeque<ActiveComparison>> active,
                                 Transition edge) {
        if (edge == null || !(edge.from() instanceof BranchIf outer)
                || outer.trueBranch() == null || outer.falseBranch() == null) return;
        Boolean outcome = outcome(outer, edge);
        if (outcome == null) return;
        var comparison = new ActiveComparison(outer, outcome);
        activate(active, outer, outer.condition(), comparison);
        activate(active, outer, outer.condition().inverse(), comparison);
    }

    private static void activate(Map<ComparisonKey, ArrayDeque<ActiveComparison>> active,
                                 BranchIf outer, Condition condition,
                                 ActiveComparison comparison) {
        active.computeIfAbsent(new ComparisonKey(outer.left(), outer.right(), condition),
                ignored -> new ArrayDeque<>()).push(comparison);
    }

    private static void deactivate(Map<ComparisonKey, ArrayDeque<ActiveComparison>> active,
                                   Transition edge) {
        if (edge == null || !(edge.from() instanceof BranchIf outer)
                || outer.trueBranch() == null || outer.falseBranch() == null
                || outcome(outer, edge) == null) return;
        deactivate(active, outer, outer.condition());
        deactivate(active, outer, outer.condition().inverse());
    }

    private static void deactivate(Map<ComparisonKey, ArrayDeque<ActiveComparison>> active,
                                   BranchIf outer, Condition condition) {
        var key = new ComparisonKey(outer.left(), outer.right(), condition);
        var comparisons = active.get(key);
        if (comparisons == null) return;
        comparisons.pop();
        if (comparisons.isEmpty()) active.remove(key);
    }

    private static Boolean outcome(BranchIf branch, Transition edge) {
        if (edge == branch.trueBranch()) return true;
        if (edge == branch.falseBranch()) return false;
        return null;
    }

    private static Boolean sameCondition(BranchIf outer, BranchIf inner) {
        if (outer.left() != inner.left() || outer.right() != inner.right()) return null;
        if (outer.condition() == inner.condition()) return true;
        if (outer.condition().inverse() == inner.condition()) return false;
        return null;
    }

}

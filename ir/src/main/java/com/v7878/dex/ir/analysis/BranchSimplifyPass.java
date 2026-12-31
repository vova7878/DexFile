package com.v7878.dex.ir.analysis;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.IRRewriter;
import com.v7878.dex.ir.code.BranchIf;
import com.v7878.dex.ir.code.Constant;
import com.v7878.dex.ir.code.IRInstruction;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.IntConstant;
import com.v7878.dex.ir.code.NullConstant;
import com.v7878.dex.ir.code.PhiCollector;
import com.v7878.dex.ir.code.PhiNode;
import com.v7878.dex.ir.code.Transition;
import com.v7878.dex.ir.code.enums.Condition;
import com.v7878.dex.ir.util.ReachablePhis;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Folds constant branches, comparisons implied by dominating branch outcomes,
 * and parallel edges with identical phi inputs.
 * Each replacement retains the branch's survival requirements.
 */
public final class BranchSimplifyPass implements IRPass {
    public static final BranchSimplifyPass INSTANCE = new BranchSimplifyPass();

    private BranchSimplifyPass() {
    }

    /**
     * Runs the pass over the method.
     */
    @Override
    public void pass(IRMethod method) {
        var order = IRRewriter.reachableFrom(method.entry());
        var required = new LinkedHashSet<IRValue>();
        for (var node : order) required.addAll(node.requirements());
        var decisions = new LinkedHashMap<BranchIf, Boolean>();
        int comparisons = 0;
        Map<PhiCollector, List<PhiNode>> phis = null;
        for (var node : order) {
            if (!(node instanceof BranchIf branch)) continue;
            if (reusable(branch)) comparisons++;
            if (required.contains(branch)) continue;
            var taken = evaluate(branch);
            if (taken != null) {
                decisions.put(branch, taken);
            } else if (branch.trueTarget() == branch.falseTarget()) {
                if (branch.trueTarget() instanceof PhiCollector collector) {
                    if (phis == null) phis = ReachablePhis.of(method);
                    if (!sameInputs(branch, phis.getOrDefault(collector, List.of()))) continue;
                }
                decisions.put(branch, true);
            }
        }
        if (comparisons > 1) propagate(order, required, decisions);
        IRRewriter.replaceBranches(method, decisions);
    }

    private static boolean reusable(BranchIf branch) {
        return !(branch.left() instanceof Constant && branch.right() instanceof Constant)
                && (stable(branch.left()) && stable(branch.right()));
    }

    private static boolean stable(IRValue value) {
        return !(value instanceof Constant) || value instanceof IntConstant || value == NullConstant.INSTANCE;
    }

    private static final int LESS = 1, EQUAL = 2, GREATER = 4;
    private static final int ANY = LESS | EQUAL | GREATER;

    private static int outcomes(Condition condition) {
        return switch (condition) {
            case EQ_INT, EQ_OBJ -> EQUAL;
            case NE_INT, NE_OBJ -> LESS | GREATER;
            case LT_INT -> LESS;
            case GE_INT -> GREATER | EQUAL;
            case GT_INT -> GREATER;
            case LE_INT -> LESS | EQUAL;
        };
    }

    private record Pair(IRValue left, IRValue right) {
        Pair(BranchIf branch) {
            this(branch.left(), branch.right());
        }

        Pair reversed() {
            return new Pair(right, left);
        }
    }

    private static int reverse(int mask) {
        return (mask & EQUAL) | ((mask & LESS) << 2) | ((mask & GREATER) >>> 2);
    }

    private static void propagate(List<IRInstruction> order, Set<IRValue> required,
                                  Map<BranchIf, Boolean> decisions) {
        // Intersect the possible comparison outcomes on the current dominator path.
        // Store ordered pairs separately; a query sees constraints in both directions.
        var known = new HashMap<Pair, Integer>();
        var saved = new ArrayDeque<Integer>();
        Dominators.walk(order, (node, edge) -> {
            if (edge != null && edge.from() instanceof BranchIf source && reusable(source)) {
                var pair = new Pair(source);
                int previous = known.getOrDefault(pair, ANY);
                saved.push(previous);
                int mask = outcomes(source.condition());
                known.put(pair, previous & (edge.kind() == Transition.Branch.TRUE ? mask : ANY ^ mask));
            }
            if (!(node instanceof BranchIf branch) || required.contains(branch)
                    || decisions.containsKey(branch) || !reusable(branch)) return;
            var pair = new Pair(branch);
            int possible = known.getOrDefault(pair, ANY) & reverse(known.getOrDefault(pair.reversed(), ANY));
            if (possible == ANY || possible == 0) return;
            int matching = possible & outcomes(branch.condition());
            if (matching == possible || matching == 0) decisions.put(branch, matching != 0);
        }, edge -> {
            if (edge.from() instanceof BranchIf source && reusable(source)) {
                var pair = new Pair(source);
                int previous = saved.pop();
                if (previous == ANY) known.remove(pair);
                else known.put(pair, previous);
            }
        });
    }

    private static Boolean evaluate(BranchIf branch) {
        var condition = branch.condition();
        var left = branch.left();
        var right = branch.right();
        if (left == right && condition != null) {
            return switch (condition) {
                case EQ_INT, EQ_OBJ, GE_INT, LE_INT -> true;
                case NE_INT, NE_OBJ, LT_INT, GT_INT -> false;
            };
        }
        if (condition == null
                || !(left instanceof Constant)
                || !(right instanceof Constant)) {
            return null;
        }
        if (condition.isObject()) {
            boolean equal = left.equals(right);
            return switch (condition) {
                case EQ_OBJ -> equal;
                case NE_OBJ -> !equal;
                default -> null;
            };
        }
        if (!(left instanceof IntConstant leftConstant)
                || !(right instanceof IntConstant rightConstant)) {
            return null;
        }
        int a = leftConstant.value();
        int b = rightConstant.value();
        return switch (condition) {
            case EQ_INT -> a == b;
            case NE_INT -> a != b;
            case LT_INT -> a < b;
            case GE_INT -> a >= b;
            case GT_INT -> a > b;
            case LE_INT -> a <= b;
            default -> null;
        };
    }

    private static boolean sameInputs(BranchIf branch, List<PhiNode> phis) {
        for (var node : phis) {
            var trueValue = node.get(branch.trueBranch());
            var falseValue = node.get(branch.falseBranch());
            if (trueValue == null || !trueValue.equals(falseValue)) {
                return false;
            }
        }
        return true;
    }
}

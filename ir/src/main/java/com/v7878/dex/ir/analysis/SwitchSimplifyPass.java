package com.v7878.dex.ir.analysis;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.IRRewriter;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.IntConstant;
import com.v7878.dex.ir.code.Nop;
import com.v7878.dex.ir.code.PhiCollector;
import com.v7878.dex.ir.code.PhiNode;
import com.v7878.dex.ir.code.Switch;
import com.v7878.dex.ir.code.Transition;
import com.v7878.dex.ir.util.ReachablePhis;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * Folds constant switches and drops cases equivalent to the default edge.
 */
public final class SwitchSimplifyPass implements IRPass {
    public static final SwitchSimplifyPass INSTANCE = new SwitchSimplifyPass();

    private SwitchSimplifyPass() {
    }

    @Override
    public void pass(IRMethod method) {
        var order = IRRewriter.reachable(method);
        var required = new LinkedHashSet<IRValue>();
        for (var node : order) required.addAll(node.requirements());
        Map<PhiCollector, List<PhiNode>> phis = null;
        var replacements = new LinkedHashMap<Switch, Transition>();
        for (var node : order) {
            if (!(node instanceof Switch sw)) continue;
            if (sw.key() instanceof IntConstant constant && !required.contains(sw)) {
                var selected = sw.caseBranch(constant.value());
                if (selected == null) selected = sw.defaultBranch();
                if (selected != null) replacements.put(sw, selected);
                continue;
            }
            if (phis == null) phis = ReachablePhis.of(method);
            var defaultEdge = sw.defaultBranch();
            if (defaultEdge == null) continue;
            var edges = new ArrayList<>(sw.successors());
            edges.remove(defaultEdge);
            for (var edge : edges) {
                if (!(edge.kind() instanceof Transition.SwitchCase(int key))) continue;
                if (!(defaultEdge.to() instanceof PhiCollector)) continue;
                if (edge.to() == defaultEdge.to()
                        && equivalent(edge, defaultEdge, phis.getOrDefault(defaultEdge.to(), List.of()))) {
                    IRRewriter.removeSwitchCase(sw, key);
                }
            }
        }
        replacements.forEach(SwitchSimplifyPass::replace);
        if (!replacements.isEmpty()) RedundantChecks.clearDiscarded(method, order);
    }

    private static void replace(Switch sw, Transition selected) {
        var jump = Nop.of(sw.owner());
        sw.requirements().forEach(jump::require);
        IRRewriter.replaceSwitchWithJump(sw, jump, selected);
    }

    private static boolean equivalent(Transition one, Transition other,
                                      List<PhiNode> phis) {
        for (var phi : phis) {
            var a = phi.get(one);
            var b = phi.get(other);
            if (a == null || !a.equals(b)) return false;
        }
        return true;
    }
}

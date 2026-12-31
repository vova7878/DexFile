package com.v7878.dex.ir.analysis;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.IRRewriter;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.PhiNode;
import com.v7878.dex.ir.util.ReachablePhis;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Objects;

/**
 * Collapses every phi node that resolves to a single value into that value.
 * <p>
 * A phi is collapsed when {@link PhiNode#values()} has exactly one element: its
 * pairs resolve to one value directly or through chains of phi nodes, with
 * structurally equal constants counting as one value. Every operand, phi pair
 * value and debug value that references the phi is replaced by that value. The
 * pair values dominate their edge sources, so the resolved value dominates
 * every use of the phi. A phi whose resolution is empty (a pure self or mutual
 * cycle with no value leaving it) stays. Collapsing repeats until no phi
 * resolves to a single value.
 * <p>
 * The pass leaves the phi collectors in place; {@link EmptyCollectorPass}
 * removes the collectors whose phi nodes became unreachable.
 */
public final class PhiCollapsePass implements IRPass {
    public static final PhiCollapsePass INSTANCE = new PhiCollapsePass();

    private PhiCollapsePass() {
    }

    /**
     * Runs the pass over the method.
     */
    @Override
    public void pass(IRMethod method) {
        Objects.requireNonNull(method);
        var groups = ReachablePhis.of(method).values();
        if (groups.isEmpty()) return;
        var states = new LinkedHashMap<PhiNode, State>();
        var pending = new ArrayDeque<State>();
        for (var group : groups) {
            for (var node : group) {
                var state = states.computeIfAbsent(node, State::new);
                for (var input : node.pairs().values()) {
                    if (input instanceof PhiNode phi) {
                        states.computeIfAbsent(phi, State::new).users.add(state);
                    } else {
                        state.merge(input, pending);
                    }
                }
            }
        }
        var substitution = new IdentityHashMap<IRValue, IRValue>();
        for (var state : states.values()) {
            if (state.value != null && !(state.value instanceof PhiNode)) {
                substitution.put(state.node, state.value);
            }
        }
        while (!pending.isEmpty()) {
            var state = pending.remove();
            if (state.value instanceof PhiNode) {
                substitution.remove(state.node);
            } else {
                substitution.put(state.node, state.value);
            }
            for (var user : state.users) user.merge(state.value, pending);
        }
        IRRewriter.substitute(method, substitution);
    }

    // Each node advances at most twice: unresolved, one concrete value,
    // conflicting values (represented by the node itself).
    private static final class State {
        final PhiNode node;
        final ArrayList<State> users = new ArrayList<>();
        IRValue value;

        State(PhiNode node) {
            this.node = node;
        }

        void merge(IRValue input, ArrayDeque<State> pending) {
            if (value == node || input == node || input.equals(value)) return;
            value = value == null && !(input instanceof PhiNode) ? input : node;
            pending.add(this);
        }
    }
}

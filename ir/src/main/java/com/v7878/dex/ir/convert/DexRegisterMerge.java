package com.v7878.dex.ir.convert;

import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.PhiCollector;
import com.v7878.dex.ir.code.PhiNode;
import com.v7878.dex.ir.code.Transition;
import com.v7878.dex.ir.convert.DexControlFlow.Position;
import com.v7878.dex.ir.convert.DexRegisterState.ArrayDepth;
import com.v7878.dex.ir.convert.DexRegisterState.SlotInfo;
import com.v7878.dex.ir.convert.DexRegisterState.Zero;

final class DexRegisterMerge {
    private final int registerCount;

    DexRegisterMerge(int registerCount) {
        this.registerCount = registerCount;
    }

    // A shared handler has two joins. Normal branches bypass the handler entry.
    // Create each state on its own first input, regardless of traversal order.
    boolean accept(Position target, Transition edge, DexRegisterState incoming) {
        if (edge.isCatch()) {
            var handler = target.catchEntry;
            if (target.handlerInput == null) {
                target.handlerInput = seed(target, handler, edge, incoming);
            } else if (!merge(edge, target, target.handlerInput, incoming)) {
                return false;
            }
            if (target.collector == null) return true;
            edge = handler.next();
            incoming = target.handlerInput;
        }
        if (target.collector == null) {
            // A single predecessor updates its output in place.
            target.before = incoming;
            return true;
        }
        if (target.before == null) {
            target.before = seed(target, target.collector, edge, incoming);
            return true;
        }
        return merge(edge, target, target.before, incoming);
    }

    private static PhiNode phi(PhiCollector collector, Transition edge, IRValue value) {
        if (value == null) return null;
        var node = PhiNode.of(collector);
        node.add(edge, value);
        return node;
    }

    private DexRegisterState seed(Position target, PhiCollector collector,
                                  Transition edge, DexRegisterState incoming) {
        var state = new DexRegisterState(registerCount);
        for (int i = 0; i < registerCount; i++) {
            target.location.register = i;
            var kind = incoming.slotInfo(target, i);
            switch (kind) {
                case null -> {
                }
                case ZERO -> state.putZero(target, i, new Zero(
                        phi(collector, edge, incoming.zero(target, i, 0)),
                        phi(collector, edge, incoming.zero(target, i, 1)),
                        phi(collector, edge, incoming.zero(target, i, 2))));
                case IF, JD -> state.putAlternatives(target, i, kind,
                        phi(collector, edge, incoming.raw(i, true)),
                        phi(collector, edge, incoming.raw(i, false)));
                case LU -> {
                    var reference = incoming.rawArray(i);
                    if (reference == null) {
                        state.putSingle(target, i, TypeKind.U, incoming.rawUninit(i));
                    } else {
                        state.putSingle(target, i, reference.withObj(phi(collector, edge, reference.obj())));
                    }
                }
            }
        }
        return state;
    }

    // A provisional null array can deliver a different value when its type becomes known.
    // Replace that edge's pair; only a change in available kinds requires another transfer.
    private boolean merge(Transition transition, Position current,
                          DexRegisterState before, DexRegisterState incoming) {
        boolean changed = false;
        for (int i = 0; i < registerCount; i++) {
            current.location.register = i;
            var previousKind = before.slotInfo(current, i);
            var incomingKind = incoming.slotInfo(current, i);
            if (previousKind == null) continue;
            if (incomingKind == null || previousKind != incomingKind
                    && (previousKind == SlotInfo.JD || incomingKind == SlotInfo.JD
                    || previousKind != SlotInfo.ZERO && incomingKind != SlotInfo.ZERO)) {
                before.clear(current, i);
                changed = true;
                continue;
            }
            // Zero can still be read as int, float or null. Intersect its interpretations
            // with the other input, preserving the matching phi for each surviving kind.
            var kind = previousKind == SlotInfo.ZERO ? incomingKind : previousKind;
            switch (kind) {
                case ZERO -> {
                    for (int slot = 0; slot < 3; slot++) {
                        var phi = (PhiNode) before.zero(current, i, slot);
                        phi.put(transition, incoming.zero(current, i, slot));
                    }
                }
                case IF, JD -> {
                    var first = previousKind == SlotInfo.ZERO ? before.zero(current, i, 0) : before.raw(i, true);
                    var second = previousKind == SlotInfo.ZERO ? before.zero(current, i, 1) : before.raw(i, false);
                    var left = incomingKind == SlotInfo.ZERO ? incoming.zero(current, i, 0) : incoming.raw(i, true);
                    var right = incomingKind == SlotInfo.ZERO ? incoming.zero(current, i, 1) : incoming.raw(i, false);
                    var primary = addInput(first, transition, left);
                    var secondary = addInput(second, transition, right);
                    if (previousKind != kind || primary != first || secondary != second) {
                        before.putAlternatives(current, i, kind, primary, secondary);
                        changed = true;
                    }
                }
                case LU -> {
                    var old = previousKind == SlotInfo.ZERO ? null : before.rawArray(i);
                    var next = incomingKind == SlotInfo.ZERO ? null : incoming.rawArray(i);
                    if (previousKind == SlotInfo.LU && old == null
                            || incomingKind == SlotInfo.LU && next == null) {
                        // Uninitialized references can only meet the same allocation.
                        if (before.rawUninit(i) != incoming.rawUninit(i)) {
                            before.clear(current, i);
                            changed = true;
                        }
                    } else if (old == null) {
                        var phi = (PhiNode) before.zero(current, i, 2);
                        phi.put(transition, next.obj());
                        before.putSingle(current, i, next.withObj(phi));
                        changed = true;
                    } else if (next == null) {
                        ((PhiNode) old.obj()).put(transition, incoming.zero(current, i, 2));
                    } else {
                        ((PhiNode) old.obj()).put(transition, next.obj());
                        var merged = ArrayDepth.merge(old, next, old.obj());
                        if (merged.depth() != old.depth() || merged.component() != old.component()) {
                            before.putSingle(current, i, merged);
                            changed = true;
                        }
                    }
                }
            }
        }
        return changed;
    }

    private static IRValue addInput(IRValue phi, Transition edge, IRValue value) {
        if (phi == null || value == null) return null;
        ((PhiNode) phi).put(edge, value);
        return phi;
    }
}

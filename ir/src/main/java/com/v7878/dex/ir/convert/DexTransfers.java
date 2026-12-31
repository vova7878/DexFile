package com.v7878.dex.ir.convert;

import com.v7878.dex.ir.code.CatchHandlerEntry;
import com.v7878.dex.ir.code.Constant;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.Parameter;
import com.v7878.dex.ir.code.PhiNode;
import com.v7878.dex.ir.code.Transition;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * Parallel copies on normal edges, scheduled before the uniform low-register shift.
 */
final class DexTransfers {
    // A null destination saves the source. A negative offset reads its original home.
    record Copy(PhiNode destination, IRValue source, int offset) {
    }

    private static final class Move {
        final PhiNode destination;
        final IRValue source;
        int offset = -1;
        int blockers;
        Move low;
        Move high;

        Move(PhiNode destination, IRValue source) {
            this.destination = destination;
            this.source = source;
        }

        void block(Move writer) {
            if (writer != null && writer != this) {
                writer.blockers++;
                if (low == null) {
                    low = writer;
                } else {
                    high = writer;
                }
            }
        }

        void release(ArrayDeque<Move> ready) {
            if (low != null && --low.blockers == 0) {
                ready.add(low);
            }
            if (high != null && --high.blockers == 0) {
                ready.add(high);
            }
        }
    }

    private final Map<Transition, List<Copy>> copies = new IdentityHashMap<>();
    int temporaryWords;

    DexTransfers(DexPlan plan, DexRegisters regs) {
        for (var pos : plan.order) {
            if (pos.phis.isEmpty() || pos.node instanceof CatchHandlerEntry) {
                continue;
            }
            for (var edge : pos.node.predecessors()) {
                if (plan.positions.containsKey(edge.from())) {
                    schedule(plan, regs, pos, edge);
                }
            }
        }
    }

    boolean hasCopies(Transition edge) {
        return copies.containsKey(edge);
    }

    List<Copy> get(Transition edge) {
        return copies.get(edge);
    }

    private void schedule(DexPlan plan, DexRegisters regs, DexPlan.Position pos, Transition edge) {
        var pending = new LinkedHashSet<Move>();
        var writers = new HashMap<Integer, Move>();
        for (var phi : pos.phis) {
            var source = phi.get(edge);
            int dst = regs.reg(phi);
            // Parameters occupy a separate incoming window above all destinations.
            if (!(source instanceof Parameter || source instanceof Constant) && regs.reg(source) == dst) {
                continue;
            }
            var move = new Move(phi, source);
            pending.add(move);
            writers.put(dst, move);
            if (plan.width(phi) == 2) {
                writers.put(dst + 1, move);
            }
        }
        if (pending.isEmpty()) {
            return;
        }
        // A move-wide reads both halves before writing either, even for a one-word shift.
        for (var move : pending) {
            if (!(move.source instanceof Parameter || move.source instanceof Constant)) {
                int src = regs.reg(move.source);
                move.block(writers.get(src));
                if (plan.width(move.source) == 2) {
                    move.block(writers.get(src + 1));
                }
            }
        }
        var ready = new ArrayDeque<Move>();
        for (var move : pending) {
            if (move.blockers == 0) {
                ready.add(move);
            }
        }
        // Only a source that blocks a writer can break a cycle. In particular,
        // never stage a constant or an incoming argument to free a local word.
        pending.removeIf(move -> move.low == null);
        var result = new ArrayList<Copy>();
        copies.put(edge, result);
        int used = 0;
        int saved = 0;
        while (!pending.isEmpty() || !ready.isEmpty() || saved != 0) {
            if (ready.isEmpty()) {
                // Preserve an unread source and unblock the writers of its words.
                var move = pending.removeFirst();
                move.offset = used;
                used += plan.width(move.source);
                temporaryWords = Math.max(temporaryWords, used);
                saved++;
                result.add(new Copy(null, move.source, move.offset));
                move.release(ready);
                continue;
            }
            var move = ready.remove();
            if (move.offset < 0) {
                pending.remove(move);
                move.release(ready);
            } else if (--saved == 0) {
                used = 0;
            }
            result.add(new Copy(move.destination, move.source, move.offset));
        }
    }
}

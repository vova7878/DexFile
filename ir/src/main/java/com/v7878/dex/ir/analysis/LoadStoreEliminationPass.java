package com.v7878.dex.ir.analysis;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.IRRewriter;
import com.v7878.dex.ir.code.ArrayGet;
import com.v7878.dex.ir.code.ArrayPut;
import com.v7878.dex.ir.code.FillArrayData;
import com.v7878.dex.ir.code.IRInstruction;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.NewArray;
import com.v7878.dex.ir.code.iface.PlainExecution;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Objects;

/**
 * Forwards the last int or long store to matching reads of a fresh, non-escaping
 * array on a straight-line normal path. The accesses retain their exception edges.
 */
public final class LoadStoreEliminationPass implements IRPass {
    public static final LoadStoreEliminationPass INSTANCE = new LoadStoreEliminationPass();

    private LoadStoreEliminationPass() {
    }

    @Override
    public void pass(IRMethod method) {
        Objects.requireNonNull(method);
        var aliases = AliasAnalysis.analyze(method);
        var replacements = new LinkedHashMap<IRValue, IRValue>();
        var visited = new LinkedHashSet<IRInstruction>();
        for (var root : IRRewriter.reachableFrom(method.entry())) {
            ArrayPut store = null;
            for (var node = root; node != null && visited.add(node); ) {
                switch (node) {
                    case ArrayPut put -> store = eligible(put, aliases) ? put : null;
                    case ArrayGet get -> {
                        if (store != null && store.array() == get.array()
                                && store.componentKind() == get.componentKind()
                                && store.index().equals(get.index()) && get.requirements().isEmpty()) {
                            replacements.put(get, store.value());
                        }
                    }
                    case FillArrayData ignored -> store = null;
                    default -> {
                        if (node.canThrow()) store = null;
                    }
                }
                if (!(node instanceof PlainExecution plain) || plain.next() == null) break;
                var next = plain.next().to();
                if (next.predecessors().size() != 1) break;
                node = next;
            }
        }
        if (!replacements.isEmpty()) IRRewriter.substitute(method, replacements);
    }

    private static boolean eligible(ArrayPut put, AliasAnalysis aliases) {
        // Narrow stores truncate; an object load can refine the verifier type.
        return put.array() instanceof NewArray && aliases.escape(put.array()) == AliasAnalysis.Escape.NO_ESCAPE
                && switch (put.componentKind()) {
            case I, J -> true;
            default -> false;
        };
    }
}

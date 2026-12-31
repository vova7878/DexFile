package com.v7878.dex.ir.analysis;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.IRRewriter;
import com.v7878.dex.ir.UseIndex;
import com.v7878.dex.ir.code.IRInstruction;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;

/**
 * Executes passes with analyses captured from one graph state before each pass.
 */
public final class PassManager {
    /**
     * Immutable analyses over the graph state at capture; graph objects remain mutable.
     */
    public interface AnalysisCache {
        UseIndex uses();

        Dominators dominators();

        LoopInfo loops();
    }

    private static final class Snapshot implements AnalysisCache {
        private final UseIndex uses;
        private final Dominators dominators;
        private final LoopInfo loops;
        private boolean valid = true;

        Snapshot(IRMethod method) {
            var order = IRRewriter.reachableFrom(method.entry());
            var reachable = new LinkedHashSet<IRInstruction>();
            reachable.addAll(order);
            uses = UseIndex.compute(method);
            dominators = Dominators.compute(method.entry(), reachable);
            loops = LoopInfo.compute(method);
        }

        private void check() {
            if (!valid) throw new IllegalStateException("Analysis snapshot invalidated");
        }

        public UseIndex uses() {
            check();
            return uses;
        }

        public Dominators dominators() {
            check();
            return dominators;
        }

        public LoopInfo loops() {
            check();
            return loops;
        }

        void invalidate() {
            valid = false;
        }
    }

    @FunctionalInterface
    public interface Pass {
        void pass(IRMethod method, AnalysisCache analyses);
    }

    private PassManager() {
    }

    public static AnalysisCache snapshot(IRMethod method) {
        return new Snapshot(Objects.requireNonNull(method));
    }

    public static void run(IRMethod method, List<? extends Pass> passes, boolean verifyEach) {
        Objects.requireNonNull(method);
        var passList = List.copyOf(passes);
        VerifyPass.verifyComplete(method);
        for (var pass : passList) {
            var cache = new Snapshot(method);
            try {
                pass.pass(method, cache);
                if (verifyEach) VerifyPass.verifyComplete(method);
            } finally {
                cache.invalidate();
            }
        }
        if (!verifyEach) VerifyPass.verifyComplete(method);
    }

    public static void runLegacy(IRMethod method, List<? extends IRPass> passes, boolean verifyEach) {
        run(method, passes.stream().<Pass>map(pass -> (m, cache) -> pass.pass(m)).toList(), verifyEach);
    }
}

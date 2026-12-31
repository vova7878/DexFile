package com.v7878.dex.ir.analysis;

import static com.v7878.dex.util.Ids.THROWABLE;

import com.v7878.dex.analysis.TypeResolver;
import com.v7878.dex.immutable.TypeId;
import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.IRRewriter;
import com.v7878.dex.ir.code.CatchHandlerEntry;
import com.v7878.dex.ir.code.IRInstruction;
import com.v7878.dex.ir.code.NullConstant;
import com.v7878.dex.ir.code.Throw;
import com.v7878.dex.ir.code.Transition;
import com.v7878.dex.ir.code.iface.Throwing;

import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

/**
 * Bypasses an always-throwing instruction and its handler entry when every possible
 * exception selects the same catch edge. A thrown reference may be a subtype of its
 * declared type or null, in which case the exception is a NullPointerException.
 * <p>
 * Dispatch is retained when either instruction carries survival requirements or the
 * handler entry, its exception or its phis are used. The handler continuation keeps
 * its phi inputs on the redirected edges.
 * <p>
 * See {@link ResolverAlwaysThrowSimplifyPass} for hierarchy-aware matching.
 */
public final class AlwaysThrowSimplifyPass implements IRPass {
    private static final TypeId NPE = TypeId.of(NullPointerException.class);
    public static final AlwaysThrowSimplifyPass INSTANCE =
            new AlwaysThrowSimplifyPass();

    private AlwaysThrowSimplifyPass() {
    }

    /**
     * Runs the pass over the method.
     */
    @Override
    public void pass(IRMethod method) {
        Objects.requireNonNull(method);
        simplify(method, null);
    }

    static void simplify(IRMethod method, TypeResolver resolver) {
        var initiallyReachable = IRRewriter.reachable(method);
        var order = initiallyReachable;
        while (true) {
            var liveHandlers = new LinkedHashSet<CatchHandlerEntry>();
            for (var value : IRRewriter.usedValues(method)) {
                if (value.source() instanceof CatchHandlerEntry handler) {
                    liveHandlers.add(handler);
                }
            }
            boolean changed = false;
            for (var instruction : order) {
                if (trySimplify(method, instruction, resolver, liveHandlers)) {
                    changed = true;
                }
            }
            if (!changed) break;
            order = IRRewriter.reachable(method);
        }
        var reachable = new LinkedHashSet<IRInstruction>();
        reachable.addAll(order);
        for (var instruction : initiallyReachable) {
            if (!reachable.contains(instruction)) {
                IRRewriter.clearSuccessors(instruction);
            }
        }
    }

    private static boolean trySimplify(IRMethod method, IRInstruction instruction,
                                       TypeResolver resolver, Set<CatchHandlerEntry> liveHandlers) {
        if (!(instruction instanceof Throwing throwing) || !instruction.requirements().isEmpty()) {
            return false;
        }
        var classification = AlwaysThrows.analyze(instruction);
        if (!classification.alwaysThrows()) {
            return false;
        }
        var matching = matchingCatch(throwing, classification.thrownType(),
                resolver);
        if (matching == null) {
            return false;
        }
        if (!(matching.to() instanceof CatchHandlerEntry handler)
                || !handler.requirements().isEmpty() || liveHandlers.contains(handler)) {
            return false;
        }
        var handlerNext = handler.next();
        if (handlerNext == null) {
            return false;
        }
        var next = handlerNext.to();
        if (next == instruction || next == handler || next == method.exit()
                || next instanceof CatchHandlerEntry) {
            return false;
        }
        // In verified SSA the handler continuation inputs are available on
        // every incoming catch edge unless defined by the handler itself.
        // The liveHandlers check above excludes those definitions.
        var fresh = IRRewriter.redirectPredecessors(instruction, next);
        if (fresh.isEmpty()) {
            return false;
        }
        IRRewriter.copyPhiPairs(handlerNext, fresh);
        IRRewriter.clearSuccessors(instruction);
        return true;
    }

    private static boolean covers(TypeId caught, TypeId thrown, TypeResolver resolver) {
        return thrown.equals(caught)
                || resolver != null && resolver.isAssignable(thrown, caught, false, true);
    }

    private static Transition matchingCatch(Throwing throwing, TypeId thrownType,
                                            TypeResolver resolver) {
        boolean dynamic = throwing instanceof Throw thr && !(thr.exception() instanceof NullConstant);
        for (var transition : throwing.successors()) {
            switch (transition.kind()) {
                case Transition.CatchAll ignored -> {
                    return transition;
                }
                case Transition.Catch(TypeId type) -> {
                    if (type.equals(THROWABLE)) return transition;
                    if (thrownType == null) return null;
                    if (covers(type, thrownType, resolver)) {
                        return !dynamic || covers(type, NPE, resolver) ? transition : null;
                    }
                    // A failed upper-bound test cannot exclude a matching runtime subtype.
                    if (dynamic || resolver == null
                            || resolver.isAssignable(thrownType, type, true, true)) {
                        return null;
                    }
                }
                default -> { /* normal edge */ }
            }
        }
        return null;
    }
}

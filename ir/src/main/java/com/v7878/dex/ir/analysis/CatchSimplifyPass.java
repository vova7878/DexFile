package com.v7878.dex.ir.analysis;

import static com.v7878.dex.util.Ids.THROWABLE;

import com.v7878.dex.analysis.TypeResolver;
import com.v7878.dex.immutable.TypeId;
import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.IRRewriter;
import com.v7878.dex.ir.code.IRInstruction;
import com.v7878.dex.ir.code.Transition;
import com.v7878.dex.ir.code.iface.Throwing;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;

/**
 * Simplifies the ordered catch lists of the reachable throwing instructions by
 * removing handler branches that can never be taken.
 * <p>
 * A {@code catch(java.lang.Throwable)} absorbs every exception, so every catch
 * entry after it is unreachable and is removed, and the Throwable edge is
 * converted to the catch-all edge to the same handler. Entries after an
 * existing catch-all edge are removed too. Phi pairs keyed by removed catch
 * edges are dropped, and phi pairs keyed by a converted Throwable edge move to
 * the fresh catch-all edge.
 * <p>
 * Handler instructions that lose their last predecessor are left in the graph
 * with their successors cleared, so the reachable graph keeps no predecessor
 * outside it and the unreachable-code cleanup can remove them; handlers still
 * reached by another throwing instruction stay. The pass is a singleton and is
 * deterministic and idempotent.
 * <p>
 * {@link ResolverCatchSimplifyPass} additionally drops a typed catch shadowed
 * by an earlier typed catch according to a {@link TypeResolver}.
 */
public final class CatchSimplifyPass implements IRPass {
    public static final CatchSimplifyPass INSTANCE = new CatchSimplifyPass();

    private CatchSimplifyPass() {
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
        boolean changed = false;
        for (var instruction : initiallyReachable) {
            if (instruction instanceof Throwing throwing) {
                changed |= simplifyCatches(throwing, resolver);
            }
        }
        if (!changed) return;
        var reachable = new LinkedHashSet<IRInstruction>();
        reachable.addAll(IRRewriter.reachable(method));
        for (var instruction : initiallyReachable) {
            if (!reachable.contains(instruction)) {
                IRRewriter.clearSuccessors(instruction);
            }
        }
    }

    private static boolean simplifyCatches(Throwing throwing,
                                           TypeResolver resolver) {
        var successors = throwing.successors();
        var drop = new ArrayList<TypeId>();
        var kept = resolver == null ? null : new ArrayList<TypeId>();
        boolean afterAbsorb = false;
        TypeId throwable = null;
        for (var transition : successors) {
            if (afterAbsorb) {
                if (transition.kind() instanceof Transition.Catch(TypeId type)) {
                    drop.add(type);
                }
                continue;
            }
            switch (transition.kind()) {
                case Transition.Catch(TypeId type) -> {
                    if (THROWABLE.equals(type)) {
                        throwable = type;
                        afterAbsorb = true;
                    } else if (resolver != null) {
                        if (isShadowed(type, kept, resolver)) {
                            drop.add(type);
                        } else {
                            kept.add(type);
                        }
                    }
                }
                case Transition.CatchAll ignored -> afterAbsorb = true;
                default -> { /* nop */ }
            }
        }
        for (var type : drop) {
            IRRewriter.removeCatchEdge(throwing, type);
        }
        if (throwable != null) {
            IRRewriter.replaceCatchWithCatchAll(throwing, throwable);
        }
        return !drop.isEmpty() || throwable != null;
    }

    private static boolean isShadowed(TypeId type, List<TypeId> kept,
                                      TypeResolver resolver) {
        for (var earlier : kept) {
            if (earlier.equals(type)
                    || resolver.isAssignable(type, earlier, false, true)) {
                return true;
            }
        }
        return false;
    }
}

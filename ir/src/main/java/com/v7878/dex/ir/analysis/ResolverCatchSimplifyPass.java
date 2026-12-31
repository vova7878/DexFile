package com.v7878.dex.ir.analysis;

import com.v7878.dex.analysis.TypeResolver;
import com.v7878.dex.ir.IRMethod;

import java.util.Objects;

/**
 * Simplifies the catch lists with hierarchy knowledge from a
 * {@link TypeResolver}.
 * <p>
 * This is the resolver-aware variant of {@link CatchSimplifyPass}: the
 * Throwable-to-catch-all rule and the removal of entries after an absorbing
 * edge apply as in the resolver-free pass, and in addition a typed catch entry
 * is dropped when an earlier kept typed catch has the same exception type or a
 * supertype of it, {@code resolver.isAssignable(type, earlierType, false, true)}:
 * an exception of the later type would always be caught by the earlier entry
 * first. Only a definitely resolved assignment counts; unknown relations keep
 * the entry.
 * <p>
 * Phi pairs keyed by removed edges are dropped, the converted Throwable edge
 * keeps its pairs on the new catch-all edge, and handlers that become
 * unreachable have their successors cleared. The pass is deterministic and
 * idempotent.
 */
public final class ResolverCatchSimplifyPass implements IRPass {
    private final TypeResolver resolver;

    /**
     * Constructs the pass over the given type resolver.
     *
     * @throws NullPointerException the resolver is {@code null}
     */
    public ResolverCatchSimplifyPass(TypeResolver resolver) {
        this.resolver = Objects.requireNonNull(resolver);
    }

    /**
     * Runs the pass over the method.
     */
    @Override
    public void pass(IRMethod method) {
        Objects.requireNonNull(method);
        CatchSimplifyPass.simplify(method, resolver);
    }
}

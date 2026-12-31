package com.v7878.dex.ir.analysis;

import com.v7878.dex.analysis.TypeResolver;
import com.v7878.dex.ir.IRMethod;

import java.util.Objects;

/**
 * Removes redundant casts using proven subtype relations as well as exact type matches.
 */
public final class ResolverCheckCastSimplifyPass implements IRPass {
    private final TypeResolver resolver;

    /**
     * Constructs the pass over the given type resolver.
     *
     * @throws NullPointerException the resolver is {@code null}
     */
    public ResolverCheckCastSimplifyPass(TypeResolver resolver) {
        this.resolver = Objects.requireNonNull(resolver);
    }

    /**
     * Runs the pass over the method.
     */
    @Override
    public void pass(IRMethod method) {
        Objects.requireNonNull(method);
        CheckCastSimplifyPass.simplify(method, resolver);
    }
}

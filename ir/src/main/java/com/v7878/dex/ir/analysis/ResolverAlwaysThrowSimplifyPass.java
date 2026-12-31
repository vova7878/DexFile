package com.v7878.dex.ir.analysis;

import com.v7878.dex.analysis.TypeResolver;
import com.v7878.dex.ir.IRMethod;

import java.util.Objects;

/**
 * Applies {@link AlwaysThrowSimplifyPass} with hierarchy knowledge from a {@link TypeResolver}.
 * A typed handler must cover the entire thrown type and, for nullable references, the
 * NullPointerException raised by throwing null. Only a known exact exception can skip
 * an earlier typed handler that the resolver proves cannot match.
 */
public final class ResolverAlwaysThrowSimplifyPass implements IRPass {
    private final TypeResolver resolver;

    /**
     * Constructs the pass over the given type resolver.
     *
     * @throws NullPointerException the resolver is {@code null}
     */
    public ResolverAlwaysThrowSimplifyPass(TypeResolver resolver) {
        this.resolver = Objects.requireNonNull(resolver);
    }

    /**
     * Runs the pass over the method.
     */
    @Override
    public void pass(IRMethod method) {
        Objects.requireNonNull(method);
        AlwaysThrowSimplifyPass.simplify(method, resolver);
    }
}

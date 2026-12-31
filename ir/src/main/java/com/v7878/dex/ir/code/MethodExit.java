package com.v7878.dex.ir.code;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.TypeKind;

import java.util.List;

/**
 * The per-method exit node: type {@code void}, no successors.
 * <p>
 * In a complete method, normal edges to {@link IRMethod#exit()} come from returns.
 * A catch-all edge to the exit propagates an uncaught exception to the caller.
 */
public final class MethodExit extends IRInstruction {
    public MethodExit(IRMethod owner) {
        super(owner);
    }

    /**
     * Creates a separate exit without replacing {@link IRMethod#exit()}.
     */
    public static MethodExit of(IRMethod owner) {
        return new MethodExit(owner);
    }

    @Override
    public boolean canThrow() {
        return false;
    }

    @Override
    public TypeKind kind() {
        return TypeKind.V;
    }

    @Override
    public List<Transition> successors() {
        return List.of();
    }
}

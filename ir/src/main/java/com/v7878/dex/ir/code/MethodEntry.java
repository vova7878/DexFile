package com.v7878.dex.ir.code;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.TypeKind;

/**
 * The per-method entry pseudo-instruction: type {@code void}, one normal
 * successor, no incoming edges.
 * <p>
 * Start traversal at {@link IRMethod#entry()}. Its successor may be a debug
 * instruction. The entry itself emits no code.
 */
public final class MethodEntry extends PlainInstruction {
    public MethodEntry(IRMethod owner) {
        super(owner);
    }

    /**
     * Creates an unlinked entry without replacing {@link IRMethod#entry()}.
     */
    public static MethodEntry of(IRMethod owner) {
        return new MethodEntry(owner);
    }

    @Override
    public boolean canThrow() {
        return false;
    }

    @Override
    public TypeKind kind() {
        return TypeKind.V;
    }
}

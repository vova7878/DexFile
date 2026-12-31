package com.v7878.dex.ir.code;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.TypeKind;

/**
 * A control-flow placeholder with no result or side effects.
 */
public final class Nop extends PlainInstruction {
    public Nop(IRMethod owner) {
        super(owner);
    }

    /**
     * Constructs an instruction with every declarative slot unset.
     */
    public static Nop of(IRMethod owner) {
        return new Nop(owner);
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

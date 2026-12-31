package com.v7878.dex.ir.code;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.TypeKind;

/**
 * A {@code void} return; its only normal successor is the method exit.
 */
public final class ReturnVoid extends PlainInstruction {
    public ReturnVoid(IRMethod owner) {
        super(owner);
    }

    /**
     * Constructs an instruction with every declarative slot unset.
     */
    public static ReturnVoid of(IRMethod owner) {
        return new ReturnVoid(owner);
    }

    @Override
    protected void checkNextTarget(IRInstruction to) {
        if (to != owner().exit()) {
            throw new IllegalArgumentException("A return must target the method exit");
        }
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

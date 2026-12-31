package com.v7878.dex.ir.code;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.TypeKind;

/**
 * The merge point of a region: a plain marker like a {@code nop} with one normal
 * successor. It keeps no registry of the phi values defined at it - a phi is part
 * of the method only where a use reaches it, like any other value.
 */
public sealed class PhiCollector extends PlainInstruction
        permits CatchHandlerEntry {

    public PhiCollector(IRMethod owner) {
        super(owner);
    }

    /**
     * Constructs an instruction with every declarative slot unset.
     */
    public static PhiCollector of(IRMethod owner) {
        return new PhiCollector(owner);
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

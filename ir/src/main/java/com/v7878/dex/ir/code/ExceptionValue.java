package com.v7878.dex.ir.code;

import com.v7878.dex.ir.TypeKind;

/**
 * The caught exception of one catch handler: an initialized reference, defined by the
 * {@link CatchHandlerEntry}.
 */
public final class ExceptionValue extends IRValue {
    private final CatchHandlerEntry entry;

    ExceptionValue(CatchHandlerEntry entry) {
        this.entry = entry;
    }

    @Override
    public CatchHandlerEntry source() {
        return entry;
    }

    @Override
    public TypeKind kind() {
        return TypeKind.L;
    }

    public CatchHandlerEntry entry() {
        return entry;
    }
}

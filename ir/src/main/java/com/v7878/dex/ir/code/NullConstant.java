package com.v7878.dex.ir.code;

import com.v7878.dex.ir.TypeKind;

/**
 * The {@code null} constant of the reference kind.
 */
public final class NullConstant extends Constant {
    public static final NullConstant INSTANCE = new NullConstant();

    private NullConstant() {
    }

    @Override
    public TypeKind kind() {
        return TypeKind.L;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof NullConstant;
    }

    @Override
    public int hashCode() {
        return NullConstant.class.hashCode();
    }

    @Override
    public String toString() {
        return "NullConstant";
    }
}

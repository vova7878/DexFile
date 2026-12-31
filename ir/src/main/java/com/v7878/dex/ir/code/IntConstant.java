package com.v7878.dex.ir.code;

import com.v7878.dex.ir.TypeKind;

/**
 * An {@code int} constant.
 */
public final class IntConstant extends Constant {
    public static final IntConstant ZERO = new IntConstant(0);
    private final int value;

    private IntConstant(int value) {
        this.value = value;
    }

    public static IntConstant of(int value) {
        if (value == 0) {
            return ZERO;
        }
        return new IntConstant(value);
    }

    public int value() {
        return value;
    }

    @Override
    public TypeKind kind() {
        return TypeKind.I;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof IntConstant other && other.value == value;
    }

    @Override
    public int hashCode() {
        return Integer.hashCode(value);
    }

    @Override
    public String toString() {
        return "IntConstant{" + value + "}";
    }
}

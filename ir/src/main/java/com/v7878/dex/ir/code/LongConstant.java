package com.v7878.dex.ir.code;

import com.v7878.dex.ir.TypeKind;

/**
 * A {@code long} constant.
 */
public final class LongConstant extends Constant {
    public static final LongConstant ZERO = new LongConstant(0);

    private final long value;

    private LongConstant(long value) {
        this.value = value;
    }

    public static LongConstant of(long value) {
        if (value == 0) {
            return ZERO;
        }
        return new LongConstant(value);
    }

    public long value() {
        return value;
    }

    @Override
    public TypeKind kind() {
        return TypeKind.J;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof LongConstant other && other.value == value;
    }

    @Override
    public int hashCode() {
        return Long.hashCode(value);
    }

    @Override
    public String toString() {
        return "LongConstant{" + value + "}";
    }
}

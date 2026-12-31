package com.v7878.dex.ir.code;

import com.v7878.dex.ir.TypeKind;

/**
 * A {@code double} constant, compared by raw bits.
 */
public final class DoubleConstant extends Constant {
    public static final DoubleConstant ZERO = new DoubleConstant(0);
    private final double value;

    private DoubleConstant(double value) {
        this.value = value;
    }

    public static DoubleConstant of(double value) {
        return new DoubleConstant(value);
    }

    public static DoubleConstant ofLong(long value) {
        return new DoubleConstant(Double.longBitsToDouble(value));
    }

    public double value() {
        return value;
    }

    @Override
    public TypeKind kind() {
        return TypeKind.D;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof DoubleConstant other
                && Double.doubleToRawLongBits(other.value) == Double.doubleToRawLongBits(value);
    }

    @Override
    public int hashCode() {
        return Long.hashCode(Double.doubleToRawLongBits(value));
    }

    @Override
    public String toString() {
        return "DoubleConstant{" + value + "}";
    }
}

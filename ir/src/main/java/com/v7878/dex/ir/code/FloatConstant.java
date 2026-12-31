package com.v7878.dex.ir.code;

import com.v7878.dex.ir.TypeKind;

/**
 * A {@code float} constant, compared by raw bits.
 */
public final class FloatConstant extends Constant {
    public static final FloatConstant ZERO = new FloatConstant(0);
    private final float value;

    private FloatConstant(float value) {
        this.value = value;
    }

    public static FloatConstant of(float value) {
        return new FloatConstant(value);
    }

    public static FloatConstant ofInt(int value) {
        return new FloatConstant(Float.intBitsToFloat(value));
    }

    public float value() {
        return value;
    }

    @Override
    public TypeKind kind() {
        return TypeKind.F;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof FloatConstant other
                && Float.floatToRawIntBits(other.value) == Float.floatToRawIntBits(value);
    }

    @Override
    public int hashCode() {
        return Integer.hashCode(Float.floatToRawIntBits(value));
    }

    @Override
    public String toString() {
        return "FloatConstant{" + value + "}";
    }
}

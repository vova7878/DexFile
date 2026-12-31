package com.v7878.dex.ir.code;

import com.v7878.dex.immutable.MethodHandleId;
import com.v7878.dex.ir.TypeKind;

import java.util.Objects;

/**
 * A {@code MethodHandle} constant carrying the referenced handle.
 */
public final class MethodHandleConstant extends Constant {
    private final MethodHandleId value;

    private MethodHandleConstant(MethodHandleId value) {
        this.value = value;
    }

    public static MethodHandleConstant of(MethodHandleId value) {
        return new MethodHandleConstant(Objects.requireNonNull(value));
    }

    public MethodHandleId value() {
        return value;
    }

    @Override
    public TypeKind kind() {
        return TypeKind.L;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof MethodHandleConstant other && other.value.equals(value);
    }

    @Override
    public int hashCode() {
        return value.hashCode();
    }

    @Override
    public String toString() {
        return "MethodHandleConstant{" + value + "}";
    }
}

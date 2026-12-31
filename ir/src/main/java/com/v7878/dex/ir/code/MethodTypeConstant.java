package com.v7878.dex.ir.code;

import com.v7878.dex.immutable.ProtoId;
import com.v7878.dex.ir.TypeKind;

import java.util.Objects;

/**
 * A {@code MethodType} constant carrying the referenced prototype.
 */
public final class MethodTypeConstant extends Constant {
    private final ProtoId value;

    private MethodTypeConstant(ProtoId value) {
        this.value = value;
    }

    public static MethodTypeConstant of(ProtoId value) {
        return new MethodTypeConstant(Objects.requireNonNull(value));
    }

    public ProtoId value() {
        return value;
    }

    @Override
    public TypeKind kind() {
        return TypeKind.L;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof MethodTypeConstant other && other.value.equals(value);
    }

    @Override
    public int hashCode() {
        return value.hashCode();
    }

    @Override
    public String toString() {
        return "MethodTypeConstant{" + value + "}";
    }
}

package com.v7878.dex.ir.code;

import com.v7878.dex.immutable.TypeId;
import com.v7878.dex.ir.TypeKind;

import java.util.Objects;

/**
 * A {@code Class} constant carrying the referenced type.
 */
public final class TypeConstant extends Constant {
    private final TypeId value;

    private TypeConstant(TypeId value) {
        this.value = value;
    }

    public static TypeConstant of(TypeId value) {
        return new TypeConstant(Objects.requireNonNull(value));
    }

    public TypeId value() {
        return value;
    }

    @Override
    public TypeKind kind() {
        return TypeKind.L;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof TypeConstant other && other.value.equals(value);
    }

    @Override
    public int hashCode() {
        return value.hashCode();
    }

    @Override
    public String toString() {
        return "TypeConstant{" + value + "}";
    }
}

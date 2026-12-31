package com.v7878.dex.ir.code;

import com.v7878.dex.ir.TypeKind;

import java.util.Objects;

/**
 * A {@code String} constant of the {@code java.lang.String} reference type.
 */
public final class StringConstant extends Constant {
    private final String value;

    private StringConstant(String value) {
        this.value = value;
    }

    public static StringConstant of(String value) {
        return new StringConstant(Objects.requireNonNull(value));
    }

    public String value() {
        return value;
    }

    @Override
    public TypeKind kind() {
        return TypeKind.L;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof StringConstant other && other.value.equals(value);
    }

    @Override
    public int hashCode() {
        return value.hashCode();
    }

    @Override
    public String toString() {
        return "StringConstant{" + value + "}";
    }
}

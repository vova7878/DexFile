package com.v7878.dex.ir;

import com.v7878.dex.immutable.TypeId;

import java.util.Objects;

/**
 * The kind of an IR value.
 * <p>
 * {@code I} is the 32-bit int family; boolean, byte, short and char are ints at this
 * level (a narrow value is an int known to sit in a smaller range). {@code F} is a
 * float, {@code J} a long and {@code D} a double. {@code L} is an initialized
 * reference: a class, interface or array instance, or the null constant.
 * {@code U} is a reference between its allocation and the constructor call
 * that initializes it (a {@code new-instance} result, a constructor's {@code this});
 * usable almost nowhere. {@code V} is no value; the answer of instructions that produce
 * nothing. An unset or ambiguous kind also yields {@code V}.
 */
public enum TypeKind {
    V,
    I,
    F,
    J,
    D,
    L,
    U;

    /**
     * The kind of {@code type}: {@code V} for void, {@code I} for the int family
     * (boolean, byte, short and char included), {@code F}, {@code J} and {@code D}
     * for themselves, {@code L} for a reference, an array included.
     */
    public static TypeKind of(TypeId type) {
        Objects.requireNonNull(type);
        return switch (type.getShorty()) {
            case 'V' -> V;
            case 'Z', 'B', 'S', 'C', 'I' -> I;
            case 'F' -> F;
            case 'J' -> J;
            case 'D' -> D;
            default -> L;
        };
    }
}

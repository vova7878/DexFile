package com.v7878.dex.ir.code.enums;

import com.v7878.dex.ir.TypeKind;

/**
 * A conversion between the {@code I}, {@code J}, {@code F} and {@code D} kinds, or
 * from a reference to {@code I}.
 * <p>
 * The narrow conversions ({@code INT_TO_BYTE}, {@code INT_TO_UBYTE}, {@code INT_TO_CHAR},
 * {@code INT_TO_SHORT} and {@code INT_TO_BOOLEAN}) keep their narrowing semantic while
 * producing the {@code I} kind: {@code INT_TO_BYTE} sign-extends the low byte and
 * {@code INT_TO_UBYTE} zero-extends it, as {@code INT_TO_SHORT}/{@code INT_TO_CHAR} do
 * for sixteen bits. {@code INT_TO_BOOLEAN} and {@code OBJECT_TO_BOOLEAN}, both beyond
 * the dex instruction set, map a nonzero int and a non-null reference to {@code 1}. The
 * {@code UINT_TO_*} and {@code ULONG_TO_*} conversions reinterpret an int or a long as
 * unsigned, the unsigned counterparts of {@code INT_TO_LONG/FLOAT/DOUBLE} and
 * {@code LONG_TO_FLOAT/DOUBLE}.
 */
public enum Cnv {
    INT_TO_LONG(TypeKind.I, TypeKind.J),
    INT_TO_FLOAT(TypeKind.I, TypeKind.F),
    INT_TO_DOUBLE(TypeKind.I, TypeKind.D),
    LONG_TO_INT(TypeKind.J, TypeKind.I),
    LONG_TO_FLOAT(TypeKind.J, TypeKind.F),
    LONG_TO_DOUBLE(TypeKind.J, TypeKind.D),
    FLOAT_TO_INT(TypeKind.F, TypeKind.I),
    FLOAT_TO_LONG(TypeKind.F, TypeKind.J),
    FLOAT_TO_DOUBLE(TypeKind.F, TypeKind.D),
    DOUBLE_TO_INT(TypeKind.D, TypeKind.I),
    DOUBLE_TO_LONG(TypeKind.D, TypeKind.J),
    DOUBLE_TO_FLOAT(TypeKind.D, TypeKind.F),
    INT_TO_BYTE(TypeKind.I, TypeKind.I),
    INT_TO_UBYTE(TypeKind.I, TypeKind.I),
    INT_TO_CHAR(TypeKind.I, TypeKind.I),
    INT_TO_SHORT(TypeKind.I, TypeKind.I),
    INT_TO_BOOLEAN(TypeKind.I, TypeKind.I),
    UINT_TO_LONG(TypeKind.I, TypeKind.J),
    UINT_TO_FLOAT(TypeKind.I, TypeKind.F),
    UINT_TO_DOUBLE(TypeKind.I, TypeKind.D),
    ULONG_TO_FLOAT(TypeKind.J, TypeKind.F),
    ULONG_TO_DOUBLE(TypeKind.J, TypeKind.D),
    OBJECT_TO_BOOLEAN(TypeKind.L, TypeKind.I);

    private final TypeKind source;
    private final TypeKind result;

    Cnv(TypeKind source, TypeKind result) {
        this.source = source;
        this.result = result;
    }

    /**
     * The kind of the operand the conversion reads.
     */
    public TypeKind sourceKind() {
        return source;
    }

    /**
     * The kind of the value the conversion produces.
     */
    public TypeKind resultKind() {
        return result;
    }
}

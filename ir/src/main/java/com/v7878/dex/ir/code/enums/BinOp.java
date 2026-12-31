package com.v7878.dex.ir.code.enums;

/**
 * Binary arithmetic and bitwise operation; the floating kinds accept only {@code ADD},
 * {@code SUB}, {@code MUL}, {@code DIV} and {@code REM}, and the unsigned and bitwise
 * operations are integral only.
 */
public enum BinOp {
    ADD, SUB, MUL, DIV, REM, UDIV, UREM, AND, OR, XOR, SHL, SHR, USHR;

    /**
     * Whether the operation may raise an exception in an integral kind; only integer
     * and long division and remainder do, signed or unsigned.
     */
    public boolean canThrow() {
        return this == DIV || this == REM || this == UDIV || this == UREM;
    }
}

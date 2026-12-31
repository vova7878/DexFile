package com.v7878.dex.ir.code.enums;

import com.v7878.dex.ir.TypeKind;

/**
 * A comparison operation; the prefix names the operand kind and the suffix names the
 * comparison policy.
 * <p>
 * {@code ICMPS}/{@code ICMPU} compare two {@code I} operands as signed or unsigned
 * values and {@code JCMPS}/{@code JCMPU} do the same for {@code J}. {@code FCMPL}/
 * {@code FCMPG}/{@code DCMPL}/{@code DCMPG} compare two {@code F} or {@code D}
 * operands, yielding {@code -1} for a {@code NaN} operand in the {@code L} variants
 * and {@code 1} in the {@code G} variants. {@code REF_NE} compares two references,
 * yielding {@code 1} when they differ and {@code 0} when they are equal. Every
 * comparison yields an {@code I} result.
 */
public enum CmpOp {
    ICMPS(TypeKind.I),
    ICMPU(TypeKind.I),
    JCMPS(TypeKind.J),
    JCMPU(TypeKind.J),
    FCMPL(TypeKind.F),
    FCMPG(TypeKind.F),
    DCMPL(TypeKind.D),
    DCMPG(TypeKind.D),
    REF_NE(TypeKind.L);

    private final TypeKind operandType;

    CmpOp(TypeKind operandType) {
        this.operandType = operandType;
    }

    /**
     * The kind both operands of the comparison have.
     */
    public TypeKind operandKind() {
        return operandType;
    }
}

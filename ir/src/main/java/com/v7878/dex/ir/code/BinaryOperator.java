package com.v7878.dex.ir.code;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.code.enums.BinOp;
import com.v7878.dex.ir.code.iface.Binary;

import java.util.Objects;

/**
 * A binary arithmetic or bitwise operation; the type slot names the operand and
 * result kind and the operation slot names the operation. Only integral division and
 * remainder can throw, when the divisor is zero. A long shift takes an {@code I}
 * distance. Verification rejects operations not defined for
 * the type: {@code F} and {@code D} accept {@code ADD}, {@code SUB}, {@code MUL},
 * {@code DIV} and {@code REM} only.
 */
public final class BinaryOperator extends BinaryThrowingInstruction implements Binary {
    private BinOp op;
    private TypeKind type;

    public BinaryOperator(IRMethod owner) {
        super(owner);
    }

    /**
     * Constructs an instruction with every declarative slot unset.
     */
    public static BinaryOperator of(IRMethod owner) {
        return new BinaryOperator(owner);
    }

    /**
     * Constructs a complete instruction from its declarative slots.
     */
    public static BinaryOperator of(IRMethod owner, BinOp op, TypeKind type,
                                    IRValue left, IRValue right) {
        var instruction = new BinaryOperator(owner);
        instruction.setOp(Objects.requireNonNull(op));
        instruction.setKind(Objects.requireNonNull(type));
        instruction.setLeft(Objects.requireNonNull(left));
        instruction.setRight(Objects.requireNonNull(right));
        return instruction;
    }

    public BinOp op() {
        return op;
    }

    /**
     * Fills or clears the operation slot.
     */
    public void setOp(BinOp op) {
        this.op = op;
    }

    @Override
    public TypeKind kind() {
        return type == null ? TypeKind.V : type;
    }

    /**
     * Fills or clears the type slot; only {@code I}, {@code J}, {@code F} and
     * {@code D} are accepted.
     */
    public void setKind(TypeKind type) {
        if (type != null) {
            checkType(type);
        }
        this.type = type;
    }

    private static void checkType(TypeKind type) {
        Objects.requireNonNull(type);
        switch (type) {
            case I, J, F, D -> { /* nop */ }
            default -> throw new IllegalArgumentException(
                    "An operator type expects I, J, F or D: " + type);
        }
    }

    @Override
    public boolean canThrow() {
        return op != null && op.canThrow()
                && (type == TypeKind.I || type == TypeKind.J);
    }
}

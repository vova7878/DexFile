package com.v7878.dex.ir.code;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.code.enums.UnOp;

import java.util.Objects;

/**
 * A unary arithmetic or bitwise operation; the type slot names the operand and
 * result kind and the operation slot names the operation. The instruction never
 * throws. Verification rejects operations not defined for the type: {@code NOT}
 * is defined for {@code I} and {@code J} only.
 */
public final class UnaryOperator extends UnaryInstruction {
    private UnOp op;
    private TypeKind type;

    public UnaryOperator(IRMethod owner) {
        super(owner);
    }

    /**
     * Constructs an instruction with every declarative slot unset.
     */
    public static UnaryOperator of(IRMethod owner) {
        return new UnaryOperator(owner);
    }

    /**
     * Constructs a complete instruction from its declarative slots.
     */
    public static UnaryOperator of(IRMethod owner, UnOp op, TypeKind type, IRValue operand) {
        var instruction = new UnaryOperator(owner);
        instruction.setOp(Objects.requireNonNull(op));
        instruction.setKind(Objects.requireNonNull(type));
        instruction.setOperand1(Objects.requireNonNull(operand));
        return instruction;
    }

    public UnOp op() {
        return op;
    }

    /**
     * Fills or clears the operation slot.
     */
    public void setOp(UnOp op) {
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
        return false;
    }
}

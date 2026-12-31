package com.v7878.dex.ir.code;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.code.enums.CmpOp;
import com.v7878.dex.ir.code.iface.Binary;

import java.util.Objects;

/**
 * A comparison of two operands; the operation slot names the operand kind and the
 * comparison policy, and the result is always an {@code I}. The integral comparisons
 * yield {@code -1}, {@code 0} or {@code 1}, the floating-point ones yield
 * {@code -1}, {@code 0} or {@code 1} with a {@code NaN} operand following the
 * operation's policy, and {@code REF_NE} yields {@code 1} when the references differ
 * and {@code 0} when they are equal.
 */
public final class Cmp extends BinaryInstruction implements Binary {
    private CmpOp op;

    public Cmp(IRMethod owner) {
        super(owner);
    }

    /**
     * Constructs an instruction with every declarative slot unset.
     */
    public static Cmp of(IRMethod owner) {
        return new Cmp(owner);
    }

    /**
     * Constructs a complete instruction from its declarative slots.
     */
    public static Cmp of(IRMethod owner, CmpOp op, IRValue left, IRValue right) {
        var instruction = new Cmp(owner);
        instruction.setOp(Objects.requireNonNull(op));
        instruction.setLeft(Objects.requireNonNull(left));
        instruction.setRight(Objects.requireNonNull(right));
        return instruction;
    }

    public CmpOp op() {
        return op;
    }

    /**
     * Fills or clears the operation slot.
     */
    public void setOp(CmpOp op) {
        this.op = op;
    }

    @Override
    public boolean canThrow() {
        return false;
    }

    @Override
    public TypeKind kind() {
        return TypeKind.I;
    }
}

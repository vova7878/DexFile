package com.v7878.dex.ir.code;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.code.enums.Cnv;

import java.util.Objects;

/**
 * A scalar conversion; the operand type is the conversion's source type and the produced
 * type its target type.
 */
public final class Convert extends UnaryInstruction {
    private Cnv cnv;

    public Convert(IRMethod owner) {
        super(owner);
    }

    /**
     * Constructs an instruction with every declarative slot unset.
     */
    public static Convert of(IRMethod owner) {
        return new Convert(owner);
    }

    /**
     * Constructs a complete instruction from its declarative slots.
     */
    public static Convert of(IRMethod owner, Cnv cnv, IRValue operand) {
        var instruction = new Convert(owner);
        instruction.setOp(Objects.requireNonNull(cnv));
        instruction.setOperand1(Objects.requireNonNull(operand));
        return instruction;
    }

    public Cnv op() {
        return cnv;
    }

    /**
     * Fills or clears the conversion slot.
     */
    public void setOp(Cnv cnv) {
        this.cnv = cnv;
    }

    @Override
    public boolean canThrow() {
        return false;
    }

    @Override
    public TypeKind kind() {
        return cnv == null ? TypeKind.V : cnv.resultKind();
    }
}

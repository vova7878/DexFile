package com.v7878.dex.ir.code;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.code.enums.Condition;

import java.util.Objects;

/**
 * A two-way branch on two operands of one kind: {@code int} for the ordered and
 * int equality conditions, references for the object equality conditions.
 */
public final class BranchIf extends BranchInstruction {
    private Condition condition;

    public BranchIf(IRMethod owner) {
        super(owner);
    }

    /**
     * Constructs an instruction with every declarative slot unset.
     */
    public static BranchIf of(IRMethod owner) {
        return new BranchIf(owner);
    }

    /**
     * Constructs a complete instruction from its declarative slots.
     */
    public static BranchIf of(IRMethod owner, Condition condition, IRValue left, IRValue right) {
        var instruction = new BranchIf(owner);
        instruction.setCondition(Objects.requireNonNull(condition));
        instruction.setLeft(Objects.requireNonNull(left));
        instruction.setRight(Objects.requireNonNull(right));
        return instruction;
    }

    public Condition condition() {
        return condition;
    }

    public void setCondition(Condition condition) {
        this.condition = condition;
    }

    @Override
    public boolean canThrow() {
        return false;
    }

    @Override
    public TypeKind kind() {
        return TypeKind.V;
    }
}
